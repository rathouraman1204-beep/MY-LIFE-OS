import { NextResponse } from "next/server";
import { cloudFetch } from "@/lib/cloud";
import { ACCESS_COOKIE, REFRESH_COOKIE, readAccessToken } from "@/lib/session";

export async function POST() {
  const token = await readAccessToken();
  if (token) await cloudFetch("/auth/v1/logout", token, { method: "POST" }).catch(() => null);
  const result = NextResponse.json({ ok: true });
  result.cookies.set(ACCESS_COOKIE, "", { httpOnly: true, path: "/", maxAge: 0 });
  result.cookies.set(REFRESH_COOKIE, "", { httpOnly: true, path: "/", maxAge: 0 });
  return result;
}
