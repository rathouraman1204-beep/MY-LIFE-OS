import { NextResponse } from "next/server";
import { cloudFetch, type SyncRow } from "@/lib/cloud";
import { requireOwner } from "@/lib/session";

export async function GET() {
  const owner = await requireOwner();
  if (owner.error || !owner.token || !owner.userId) return NextResponse.json({ error: owner.error }, { status: owner.status });
  const response = await cloudFetch(
    `/rest/v1/life_os_records?select=table_name,record_id,payload,updated_at,deleted_at,server_seq&user_id=eq.${owner.userId}&order=server_seq.asc&limit=5000`,
    owner.token,
  );
  if (!response.ok) return NextResponse.json({ error: "Could not export records." }, { status: 502 });
  const rows = (await response.json()) as SyncRow[];
  return NextResponse.json({
    app: "AMAX_PORTAL",
    exportedAt: new Date().toISOString(),
    counts: rows.length,
    rows,
  });
}
