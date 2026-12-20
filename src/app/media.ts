export const films: Record<string, string> = {
  Original: "none",
  Amber: "sepia(.34) saturate(1.32) contrast(1.07)",
  Alpine: "hue-rotate(14deg) saturate(.83) contrast(1.13)",
  Archive: "sepia(.48) contrast(.85)",
  Street: "saturate(.54) contrast(1.24)",
  Petal: "sepia(.2) hue-rotate(-22deg) brightness(1.1)",
  Cinema: "contrast(1.18) saturate(1.38) hue-rotate(-9deg)",
  Noir: "grayscale(1) contrast(1.16)",
};
export const initial = {
  film: "Original",
  Exposure: 0,
  Contrast: 0,
  Saturation: 0,
  Warmth: 0,
  Fade: 0,
  Border: 0,
  color: "#ffffff",
  caption: "",
};
export type Edit = typeof initial;
export type Item = {
  id: string;
  blob: Blob;
  name: string;
  edit: Edit;
  favorite?: boolean;
  trash?: boolean;
};
export function filter(e: Edit) {
  return [
    films[e.film] === "none" ? "" : films[e.film],
    `brightness(${2 ** e.Exposure}) contrast(${1 + e.Contrast / 100}) saturate(${1 + e.Saturation / 100}) sepia(${Math.abs(e.Warmth) / 180}) hue-rotate(${Math.min(0, e.Warmth) * 1.7}deg) opacity(${1 - e.Fade / 200})`,
  ]
    .join(" ")
    .trim();
}
export async function store(item?: Item): Promise<Item[]> {
  const db = await new Promise<IDBDatabase>((resolve, reject) => {
    const req = indexedDB.open("optix", 1);
    req.onupgradeneeded = () =>
      req.result.createObjectStore("roll", { keyPath: "id" });
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  return new Promise((resolve, reject) => {
    const tx = db.transaction("roll", "readwrite"),
      roll = tx.objectStore("roll");
    if (item) roll.put(item);
    const all = roll.getAll();
    tx.oncomplete = () => {
      db.close();
      resolve(all.result.reverse());
    };
    tx.onabort = () => reject(tx.error);
  });
}
export type Media = HTMLImageElement | HTMLVideoElement;
export function draw(
  m: Media,
  aspect: number,
  zoom: number,
  edit: Edit = initial,
  max = Infinity,
) {
  const c = document.createElement("canvas");
  const w = m instanceof HTMLImageElement ? m.naturalWidth : m.videoWidth,
    h = m instanceof HTMLImageElement ? m.naturalHeight : m.videoHeight;
  if (!w || !h) throw Error("No image");
  const sw = Math.min(w, h * aspect) / zoom,
    sh = sw / aspect,
    k = Math.min(1, max / Math.max(sw, sh));
  const width = Math.round(sw * k),
    height = Math.round(sh * k),
    pad = Math.round((Math.min(width, height) * edit.Border) / 100),
    extra = edit.caption ? Math.round(width * 0.06) : 0;
  c.width = width + 2 * pad;
  c.height = height + 2 * pad + extra;
  const ctx = c.getContext("2d")!;
  ctx.fillStyle = edit.color;
  ctx.fillRect(0, 0, c.width, c.height);
  ctx.filter = filter(edit);
  ctx.drawImage(m, (w - sw) / 2, (h - sh) / 2, sw, sh, pad, pad, width, height);
  ctx.filter = "none";
  if (extra) {
    ctx.fillStyle = edit.color === "#ffffff" ? "#111" : "#fff";
    ctx.textAlign = "center";
    ctx.font = `${extra * 0.43}px sans-serif`;
    ctx.fillText(
      edit.caption,
      c.width / 2,
      height + pad + extra * 0.68,
      width * 0.94,
    );
  }
  return c;
}
export function encode(c: HTMLCanvasElement, type = "image/jpeg", q = 1) {
  return new Promise<Blob>((r, j) =>
    c.toBlob((b) => (b ? r(b) : j(Error("Encoding failed"))), type, q),
  );
}
export function measure(c: HTMLCanvasElement) {
  const w = c.width,
    h = c.height,
    p = c.getContext("2d")!.getImageData(0, 0, w, h).data,
    lum = new Float32Array(w * h),
    bins = new Array<number>(64).fill(0);
  let sum = 0,
    x = 0,
    y = 0,
    sq = 0;
  for (let i = 0; i < w * h; i++) {
    const l = (lum[i] =
      p[i * 4] * 0.21 + p[i * 4 + 1] * 0.72 + p[i * 4 + 2] * 0.07);
    bins[Math.min(63, Math.floor(l / 4))]++;
    if (i > w && i % w) {
      const weight =
          Math.max(
            0,
            Math.abs(l - lum[i - 1]) + Math.abs(l - lum[i - w]) - 20,
          ) ** 2,
        u = (i % w) / w,
        v = Math.floor(i / w) / h;
      sum += weight;
      x += weight * u;
      y += weight * v;
      sq += weight * (u * u + v * v);
    }
  }
  const histogram = bins.map((b) => Math.sqrt(b / Math.max(...bins)) * 95);
  if (sum < 10000) return { histogram, guide: null };
  x /= sum;
  y /= sum;
  const spread = Math.sqrt(Math.max(0, sq / sum - x * x - y * y));
  if (spread > 0.44) return { histogram, guide: null };
  const size = Math.min(0.94, 0.58 + spread * 0.82),
    axis = (n: number) => (n < 0.42 ? 1 / 3 : n > 0.58 ? 2 / 3 : 0.5),
    place = (n: number) => Math.max(0, Math.min(1 - size, n - size * axis(n)));
  const dx = x - axis(x),
    dy = y - axis(y),
    score = Math.max(
      0,
      Math.round(
        100 - 130 * (Math.abs(dx) + Math.abs(dy) + Math.abs(spread - 0.25)),
      ),
    );
  return {
    histogram,
    guide: {
      x: place(x),
      y: place(y),
      size,
      score,
      tip:
        Math.abs(dx) > 0.07
          ? dx > 0
            ? "Pan right"
            : "Pan left"
          : Math.abs(dy) > 0.07
            ? dy > 0
              ? "Tilt down"
              : "Tilt up"
            : spread < 0.13
              ? "Move closer"
              : "Hold steady",
    },
  };
}
