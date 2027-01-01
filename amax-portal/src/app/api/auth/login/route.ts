import { NextResponse } from "next/server";
import { cloudFetch } from "@/lib/cloud";
import { ACCESS_COOKIE, REFRESH_COOKIE } from "@/lib/session";

export async function POST(request: Request) {
  const body = await request.json().catch(() => ({}));
  const email = String(body.email || "").trim();
  const password = String(body.password || "");
  if (!email || !password) return NextResponse.json({ error: "Enter the owner email and password." }, { status: 400 });
  const response = await cloudFetch("/auth/v1/token?grant_type=password", null, {
    method: "POST",
    body: JSON.stringify({ email, password }),
  });
  const payload = await response.json().catch(() => ({}));
  if (!response.ok) return NextResponse.json({ error: "Sign-in failed. Check the owner email and password." }, { status: 401 });
  const owner = await cloudFetch("/rest/v1/rpc/is_allowed_owner", payload.access_token, { method: "POST", body: "{}" });
  const allowed = owner.ok && (await owner.text()).trim() === "true";
  if (!allowed) return NextResponse.json({ error: "This account is not the authorised LIFE OS owner." }, { status: 403 });
  const result = NextResponse.json({ email: payload.user?.email || email });
  const secure = process.env.NODE_ENV === "production";
  result.cookies.set(ACCESS_COOKIE, payload.access_token, { httpOnly: true, sameSite: "lax", secure, path: "/" });
  result.cookies.set(REFRESH_COOKIE, payload.refresh_token, { httpOnly: true, sameSite: "lax", secure, path: "/" });
  return result;
}
