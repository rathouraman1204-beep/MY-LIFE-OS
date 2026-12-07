# LIFE OS — Design System

## 1. Visual Philosophy

LIFE OS balances **precision financial clarity** with **calm personal focus**. Inspired by the crisp density of Linear and Stripe alongside the warmth of structured workspace tools like Notion, the UI avoids decorative clutter, heavy blur effects, and oversized headers.

- **Dark Mode (Default):** Deep charcoal (`#0B0D10`) canvas with elevated slate-charcoal surfaces (`#111419`, `#171B22`), hairline borders (`rgba(255,255,255,0.08)`), and crisp off-white typography (`#F3F4F6`).
- **Light Mode:** Clean cool-paper canvas (`#F7F8FA`) with pure white surfaces (`#FFFFFF`), subtle warm-slate borders (`#E4E7EC`), and deep ink typography (`#111827`).
- **Configurable Accent Presets:**
  - `Indigo` (`#6366F1` — default, balanced precision)
  - `Emerald` (`#10B981` — growth & wealth)
  - `Amber` (`#F59E0B` — focused warmth)
  - `Cyan` (`#06B6D4` — technical clarity)
  - `Rose` (`#F43F5E` — high-contrast editorial)

---

## 2. Design Tokens (CSS Custom Properties)

| Token | Dark Value | Light Value | Usage |
|---|---|---|---|
| `--bg-canvas` | `#0B0D10` | `#F7F8FA` | App background |
| `--bg-surface` | `#111419` | `#FFFFFF` | Cards, sidebar, modals |
| `--bg-elevated` | `#171B22` | `#F1F3F6` | Inputs, hover states, table headers |
| `--border-subtle` | `rgba(255,255,255,0.08)` | `#E5E7EB` | Card & divider hairlines |
| `--border-strong` | `rgba(255,255,255,0.16)` | `#D1D5DB` | Focus rings, active controls |
| `--text-primary` | `#F3F4F6` | `#111827` | Headings, key figures |
| `--text-secondary` | `#9CA3AF` | `#4B5563` | Labels, metadata |
| `--text-muted` | `#6B7280` | `#6B7280` | Hints, timestamps |
| `--accent` | User preset (`#6366F1`) | User preset (`#4F46E5`) | Primary actions, active nav |
| `--success` | `#10B981` | `#059669` | Income, completed habits, surplus |
| `--warning` | `#F59E0B` | `#D97706` | Budget caution, skipped/rest indicators |
| `--danger` | `#EF4444` | `#DC2626` | Overspending, conflicts, destructive actions |

---

## 3. Typography & Numeric Precision

- **Primary UI Font:** `'Inter', system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif`
- **Monospace / Financial & Timer Numbers:** `'JetBrains Mono', ui-monospace, SFMono-Regular, Menlo, monospace`
- **Tabular Numerals:** All currency amounts, timers, percentages, and table columns apply `font-variant-numeric: tabular-nums` so numbers align vertically and never jitter during timer ticks.
- **Scale:**
  - Page Title: `1.375rem` (`22px`), weight `600`, tracking `-0.02em`
  - Section Title: `0.9375rem` (`15px`), weight `600`
  - Card KPI Value: `1.5rem` (`24px`), weight `600`, tabular-nums
  - Body: `0.875rem` (`14px`), line-height `1.5`
  - Metadata / Label: `0.75rem` (`12px`), weight `500`

---

## 4. Layout, Spacing & Responsiveness

- **Sidebar:** `240px` expanded, `68px` collapsed (`1px` right border), collapsible via toggle button or keyboard shortcut. Automatically converts to a slide-over drawer below `lg` (`1024px`).
- **Content Max Width:** `1360px` centered with `16px`–`24px` responsive padding.
- **Card System:** `10px`–`12px` border radius, `1px` subtle border, `16px`–`20px` internal padding, minimal elevation shadow in light mode.
- **Empty States:** Every empty view features a clean icon badge, clear explanation of what belongs there, and an immediate primary CTA button.

---

## 5. Motion & Accessibility Standards

- **Purposeful Motion:** Framer Motion is used sparingly for route entry (`opacity` + `4px` Y shift, `150ms`), modal transitions, and layout feedback.
- **Reduced Motion:** Respects `@media (prefers-reduced-motion: reduce)` and an explicit user preference toggle (`reducedMotion`), wrapping the app in `<MotionConfig reducedMotion="user">`.
- **Keyboard First:**
  - `Ctrl+K` / `Cmd+K`: Global Command Palette
  - `Esc`: Close modals / drawers / palette
  - Visible focus outlines (`2px solid var(--accent)`) on all interactive controls.
- **Low-Spec Optimization:** No continuous canvas shaders, no blurred full-screen backdrops over large DOM trees, and memoized chart data transforms.
