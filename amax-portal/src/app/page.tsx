"use client";

import { FormEvent, useEffect, useMemo, useState } from "react";

type Row = {
  table_name: string;
  record_id: string;
  payload: Record<string, unknown>;
  updated_at: string;
  deleted_at: string | null;
};

export default function PortalPage() {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [signedIn, setSignedIn] = useState(false);
  const [account, setAccount] = useState("");
  const [message, setMessage] = useState("");
  const [rows, setRows] = useState<Row[]>([]);
  const [counts, setCounts] = useState<Record<string, number>>({});
  const [table, setTable] = useState("transactions");
  const [query, setQuery] = useState("");
  const [busy, setBusy] = useState(false);

  async function refreshSession() {
    const response = await fetch("/api/auth/session");
    const data = await response.json();
    setSignedIn(Boolean(data.signedIn));
    setAccount(data.email || "");
    return Boolean(data.signedIn);
  }

  async function loadRecords() {
    const params = new URLSearchParams({ table, q: query, deleted: "1" });
    const response = await fetch(`/api/records?${params}`);
    const data = await response.json();
    if (!response.ok) {
      setMessage(data.error || "Could not load records.");
      return;
    }
    setRows(data.rows || []);
    setCounts(data.counts || {});
  }

  useEffect(() => {
    refreshSession().then((ok) => { if (ok) loadRecords(); });
  }, []);

  const liveTotal = useMemo(() => Object.values(counts).reduce((sum, value) => sum + value, 0), [counts]);

  async function login(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    const response = await fetch("/api/auth/login", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ email, password }) });
    const data = await response.json();
    setBusy(false);
    setPassword("");
    if (!response.ok) { setMessage(data.error || "Sign-in failed."); return; }
    setMessage("Signed in.");
    setSignedIn(true);
    setAccount(data.email || email);
    await loadRecords();
  }

  async function recover() {
    setBusy(true);
    const response = await fetch("/api/auth/recover", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ email }) });
    const data = await response.json();
    setBusy(false);
    setMessage(data.message || data.error || "Password reset failed.");
  }

  async function logout() {
    await fetch("/api/auth/logout", { method: "POST" });
    setSignedIn(false);
    setRows([]);
    setMessage("Signed out.");
  }

  async function softDelete(row: Row) {
    if (!confirm(`Delete ${row.table_name} ${row.record_id}?`)) return;
    const response = await fetch("/api/records", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ table_name: row.table_name, record_id: row.record_id, payload: row.payload, deleted: true }),
    });
    const data = await response.json();
    setMessage(response.ok ? "Record marked deleted." : data.error || "Delete failed.");
    if (response.ok) await loadRecords();
  }

  async function restore(row: Row) {
    const response = await fetch("/api/records", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ table_name: row.table_name, record_id: row.record_id, payload: row.payload, deleted: false }),
    });
    const data = await response.json();
    setMessage(response.ok ? "Record restored." : data.error || "Restore failed.");
    if (response.ok) await loadRecords();
  }

  if (!signedIn) {
    return (
      <main className="shell">
        <h1>AMAX Portal</h1>
        <p className="muted">Sign in with the owner account to manage LIFE OS cloud records.</p>
        <form className="card" onSubmit={login}>
          <label>Owner email<input value={email} onChange={(event) => setEmail(event.target.value)} /></label>
          <label>Owner password<input type={showPassword ? "text" : "password"} value={password} onChange={(event) => setPassword(event.target.value)} /></label>
          <div className="row">
            <button type="button" className="secondary" onClick={() => setShowPassword((value) => !value)}>{showPassword ? "Hide password" : "Show password"}</button>
            <button disabled={busy}>{busy ? "Signing in…" : "Sign in"}</button>
            <button type="button" className="secondary" onClick={recover}>Forgot password</button>
          </div>
          {message ? <p className={message.startsWith("If that") || message.startsWith("Signed in") ? "muted" : "error"}>{message}</p> : null}
        </form>
      </main>
    );
  }

  return (
    <main className="shell">
      <div className="row" style={{ justifyContent: "space-between" }}>
        <div>
          <h1>AMAX Portal</h1>
          <p className="muted">Signed in as {account}. Android and this portal share the staging sync records.</p>
        </div>
        <button className="secondary" onClick={logout}>Sign out</button>
      </div>
      {message ? <p>{message}</p> : null}
      <section className="card">
        <h2>Cloud synchronisation</h2>
        <p>Live cloud records: {liveTotal}</p>
        <div className="row">
          {Object.entries(counts).map(([name, count]) => <span key={name} className="muted">{name}: {count}</span>)}
        </div>
        <button onClick={loadRecords}>Refresh cloud data</button>
      </section>
      <section className="card">
        <h2>Database management</h2>
        <div className="row">
          <select value={table} onChange={(event) => setTable(event.target.value)}>
            {Object.keys(counts).map((name) => <option key={name}>{name}</option>)}
          </select>
          <input placeholder="Search records" value={query} onChange={(event) => setQuery(event.target.value)} />
          <button onClick={loadRecords}>Search</button>
          <a href="/api/export">Export data</a>
        </div>
        <table>
          <thead><tr><th>Table</th><th>ID</th><th>Updated</th><th>Status</th><th></th></tr></thead>
          <tbody>
            {rows.map((row) => (
              <tr key={`${row.table_name}:${row.record_id}`}>
                <td>{row.table_name}</td>
                <td>{row.record_id}</td>
                <td>{row.updated_at}</td>
                <td>{row.deleted_at ? "Deleted" : "Live"}</td>
                <td className="row">
                  {row.deleted_at ? <button className="secondary" onClick={() => restore(row)}>Restore</button> : <button className="secondary" onClick={() => softDelete(row)}>Delete</button>}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
      <section className="card">
        <h2>Security centre</h2>
        <p>Authentication: signed in</p>
        <p>Owner check: required on every server route</p>
        <p>Service-role key: not used by this portal</p>
        <p className="muted">Places, protection data, and local JARVIS history stay on the phone and are not listed here.</p>
      </section>
    </main>
  );
}
