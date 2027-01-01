import { NextResponse } from "next/server";
import { cloudFetch } from "@/lib/cloud";

export async function POST(request: Request) {
  const body = await request.json().catch(() => ({}));
  const email = String(body.email || "").trim();
  if (!email) return NextResponse.json({ error: "Enter the owner email." }, { status: 400 });
  const response = await cloudFetch("/auth/v1/recover", null, { method: "POST", body: JSON.stringify({ email }) });
  if (!response.ok) return NextResponse.json({ error: "Password reset failed." }, { status: 400 });
  return NextResponse.json({ message: "If that owner email is registered, a reset message was sent." });
}
