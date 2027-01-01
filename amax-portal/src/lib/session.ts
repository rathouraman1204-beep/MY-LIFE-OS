import { cookies } from "next/headers";
import { cloudFetch } from "./cloud";

export const ACCESS_COOKIE = "amax_access";
export const REFRESH_COOKIE = "amax_refresh";

export async function readAccessToken() {
  const jar = await cookies();
  return jar.get(ACCESS_COOKIE)?.value || null;
}

export async function requireOwner() {
  const token = await readAccessToken();
  if (!token) return { error: "Sign in first.", status: 401 as const, token: null, userId: null };
  const userResponse = await cloudFetch("/auth/v1/user", token);
  if (!userResponse.ok) return { error: "The session expired. Sign in again.", status: 401 as const, token: null, userId: null };
  const user = await userResponse.json();
  const ownerResponse = await cloudFetch("/rest/v1/rpc/is_allowed_owner", token, { method: "POST", body: "{}" });
  const allowed = ownerResponse.ok && (await ownerResponse.text()).trim() === "true";
  if (!allowed) return { error: "This account is not the authorised LIFE OS owner.", status: 403 as const, token: null, userId: null };
  return { error: null, status: 200 as const, token, userId: user.id as string, email: user.email as string };
}
