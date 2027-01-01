import { NextResponse } from "next/server";
import { requireOwner } from "@/lib/session";

export async function GET() {
  const owner = await requireOwner();
  if (owner.error) return NextResponse.json({ signedIn: false, error: owner.error }, { status: owner.status });
  return NextResponse.json({ signedIn: true, email: owner.email, userId: owner.userId });
}
