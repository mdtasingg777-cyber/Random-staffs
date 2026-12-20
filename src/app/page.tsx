import { db } from "@/db";
import { sql } from "drizzle-orm";
import Studio from "./studio";
import { existsSync } from "node:fs";
export const dynamic = "force-dynamic";
export default async function Home() {
  await db.execute(sql`select 1`);
  return <Studio apk={existsSync("public/nexora-debug.apk")} />;
}
