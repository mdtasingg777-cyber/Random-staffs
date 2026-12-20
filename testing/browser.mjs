import { chromium } from "playwright-core";
import packaged from "@sparticuz/chromium";
import assert from "node:assert/strict";
const browser = await chromium.launch({
  executablePath: await packaged.executablePath(),
  args: packaged.args,
  headless: true,
});
try {
  const p = await browser.newPage({
    viewport: { width: 1440, height: 900 },
    acceptDownloads: true,
  });
  const errors = [];
  p.on("pageerror", (error) => errors.push(error.message));
  const click = (name) =>
    p
      .getByRole("button", { name, exact: true })
      .first()
      .click({ timeout: 4000 });
  await p.goto(process.argv[2] || "http://localhost:3000", {
    waitUntil: "networkidle",
  });
  await p.waitForSelector(".hist i", { timeout: 4000 });
  await p.screenshot({ path: "/tmp/optix-desktop.jpg" });
  await click("Aspect ratio");
  await click("1:1");
  const frame = await p.locator(".frame").boundingBox();
  assert.ok(Math.abs(frame.width - frame.height) < 2);
  await click("Sample scene");
  await click("Edit sample in Film Lab");
  await p.waitForSelector("canvas", { timeout: 4000 });
  const pixel = () =>
    p
      .locator("canvas")
      .evaluate((c) =>
        Array.from(c.getContext("2d").getImageData(24, 24, 1, 1).data),
      );
  const original = await pixel();
  await click("Noir");
  await p.waitForFunction(() => {
    const c = document.querySelector("canvas");
    const [r, g, b] = c.getContext("2d").getImageData(24, 24, 1, 1).data;
    return r === g && g === b;
  });
  assert.notDeepEqual(await pixel(), original);
  await click("Undo");
  await p.waitForFunction((color) => {
    const c = document.querySelector("canvas");
    return Array.from(c.getContext("2d").getImageData(24, 24, 1, 1).data).every(
      (v, i) => v === color[i],
    );
  }, original);
  await click("Redo");
  await click("Save");
  await p.reload({ waitUntil: "networkidle" });
  await click("Library");
  await click("Fuji · Sample");
  assert.equal(await p.locator(".filmstrip .on").textContent(), "Noir");
  await click("Export");
  const download = p.waitForEvent("download", { timeout: 5000 });
  await p.locator("aside .primary").last().click();
  assert.match((await download).suggestedFilename(), /jpeg/);
  await click("Camera");
  await click("Library");
  await click("Favorite");
  await p.waitForSelector("article .on", { timeout: 3000 });
  await click("Favorites");
  await p.locator('article [aria-label="Trash"]').click({ timeout: 3000 });
  await p.waitForSelector(".empty", { timeout: 3000 });
  await click("Trash");
  await click("Restore");
  await p.waitForSelector(".empty", { timeout: 3000 });
  await click("All");
  await p.locator("input[type=file]").setInputFiles("public/fuji.jpg");
  await p.waitForSelector("canvas", { timeout: 4000 });
  await click("Camera");
  await p.setViewportSize({ width: 375, height: 812 });
  await p.screenshot({ path: "/tmp/optix-mobile.jpg" });
  for (const selector of [
    "nav",
    ".quick",
    ".source",
    ".capture",
    ".advanced",
    ".looks",
  ]) {
    const box = await p.locator(selector).boundingBox();
    assert.ok(
      box.x >= 0 && box.x + box.width <= 376 && box.y + box.height <= 813,
      selector,
    );
  }
  await click("Auto Frame");
  await click("Pose Coach");
  await click("Camera");
  assert.deepEqual(errors, []);
  console.log("Browser workflow passed");
} finally {
  await browser.close();
}
