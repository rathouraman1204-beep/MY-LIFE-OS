import { NextResponse } from "next/server";
import { SYNCED_TABLES, cloudFetch, type SyncRow } from "@/lib/cloud";
import { requireOwner } from "@/lib/session";

export async function GET(request: Request) {
  const owner = await requireOwner();
  if (owner.error || !owner.token || !owner.userId) return NextResponse.json({ error: owner.error }, { status: owner.status });
  const url = new URL(request.url);
  const table = url.searchParams.get("table");
  const query = url.searchParams.get("q")?.toLowerCase() || "";
  const includeDeleted = url.searchParams.get("deleted") === "1";
  let path = `/rest/v1/life_os_records?select=user_id,table_name,record_id,payload,updated_at,deleted_at,server_seq&user_id=eq.${owner.userId}&order=server_seq.asc&limit=1000`;
  if (table) path += `&table_name=eq.${encodeURIComponent(table)}`;
  if (!includeDeleted) path += "&deleted_at=is.null";
  const response = await cloudFetch(path, owner.token);
  if (!response.ok) return NextResponse.json({ error: "Could not load records." }, { status: 502 });
  const rows = (await response.json()) as SyncRow[];
  const filtered = query
    ? rows.filter((row) => `${row.table_name} ${row.record_id} ${JSON.stringify(row.payload)}`.toLowerCase().includes(query))
    : rows;
  const counts = Object.fromEntries(SYNCED_TABLES.map((name) => [name, rows.filter((row) => row.table_name === name && !row.deleted_at).length]));
  return NextResponse.json({ rows: filtered, counts, total: rows.filter((row) => !row.deleted_at).length });
}

export async function POST(request: Request) {
  const owner = await requireOwner();
  if (owner.error || !owner.token || !owner.userId) return NextResponse.json({ error: owner.error }, { status: owner.status });
  const body = await request.json().catch(() => ({}));
  const table = String(body.table_name || "");
  const recordId = String(body.record_id || "");
  if (!SYNCED_TABLES.includes(table as (typeof SYNCED_TABLES)[number]) || !recordId) {
    return NextResponse.json({ error: "Choose a supported table and record id." }, { status: 400 });
  }
  const now = new Date().toISOString();
  const payload = { ...(body.payload || {}), id: recordId, updatedAt: now };
  const response = await cloudFetch("/rest/v1/life_os_records?on_conflict=user_id,table_name,record_id", owner.token, {
    method: "POST",
    headers: { Prefer: "resolution=merge-duplicates,return=minimal" },
    body: JSON.stringify([{
      user_id: owner.userId,
      table_name: table,
      record_id: recordId,
      payload,
      updated_at: now,
      deleted_at: body.deleted ? now : null,
    }]),
  });
  if (!response.ok) return NextResponse.json({ error: "Could not save that record." }, { status: 502 });
  return NextResponse.json({ ok: true });
}
