import React, { useEffect, useId, useRef } from 'react';
import { X } from 'lucide-react';
import { cn } from '@/lib/utils';

export interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'ghost' | 'danger' | 'outline';
  size?: 'sm' | 'md' | 'lg';
}

export function Button({
  variant = 'primary',
  size = 'md',
  className,
  type = 'button',
  ...props
}: ButtonProps) {
  const sizes: Record<NonNullable<ButtonProps['size']>, string> = {
    sm: 'min-h-9 px-3 py-1.5 text-xs rounded-xl gap-1.5 max-sm:min-h-10',
    md: 'min-h-10 px-3.5 py-2 text-sm rounded-xl gap-2 max-sm:min-h-11',
    lg: 'min-h-12 px-4 py-2 text-sm rounded-xl gap-2',
  };

  return (
    <button
      type={type}
      data-variant={variant}
      className={cn(
        'inline-flex max-w-full items-center justify-center text-center font-bold leading-tight transition-colors cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed',
        'ui-button',
        sizes[size],
        className,
      )}
      {...props}
    />
  );
}

export function Card({
  className,
  children,
  ...props
}: React.HTMLAttributes<HTMLDivElement>) {
  return (
    <div
      className={cn(
        'ui-card min-w-0 p-4 sm:p-5',
        className,
      )}
      {...props}
    >
      {children}
    </div>
  );
}

export function CardHeader({
  title,
  subtitle,
  action,
  className,
}: {
  title: React.ReactNode;
  subtitle?: React.ReactNode;
  action?: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={cn('card-heading flex flex-wrap items-start justify-between gap-3 mb-3.5', className)}>
      <div className="min-w-0">
        <h3 className="text-[0.95rem] leading-snug font-extrabold text-[var(--text-primary)] tracking-tight">
          {title}
        </h3>
        {subtitle && (
          <p className="mt-1 text-xs leading-relaxed text-[var(--text-muted)]">{subtitle}</p>
        )}
      </div>
      {action && <div className="shrink-0">{action}</div>}
    </div>
  );
}

export function Badge({
  children,
  variant = 'neutral',
  className,
}: {
  children: React.ReactNode;
  variant?: 'neutral' | 'accent' | 'success' | 'warning' | 'danger';
  className?: string;
}) {
  const styles: Record<string, string> = {
    neutral: 'bg-[var(--bg-elevated)] text-[var(--text-secondary)] border-[var(--border-subtle)]',
    accent: 'bg-[var(--accent-soft)] text-[var(--accent)] border-transparent',
    success: 'bg-[var(--success-soft)] text-[var(--success)] border-transparent',
    warning: 'bg-[var(--warning-soft)] text-[var(--warning)] border-transparent',
    danger: 'bg-[var(--danger-soft)] text-[var(--danger)] border-transparent',
  };
  return (
    <span
      className={cn(
        'ui-badge inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-[11px] font-medium whitespace-nowrap',
        styles[variant],
        className,
      )}
    >
      {children}
    </span>
  );
}

export function Field({
  label,
  error,
  hint,
  children,
}: {
  label: string;
  error?: string;
  hint?: string;
  children: React.ReactNode;
}) {
  return (
    <label className="ui-field block min-w-0 space-y-1.5">
      <span className="block text-[0.825rem] font-bold text-[var(--text-secondary)]">{label}</span>
      {children}
      {hint && !error && <span className="block text-xs leading-relaxed text-[var(--text-muted)]">{hint}</span>}
      {error && <span className="block text-xs text-[var(--danger)]">{error}</span>}
    </label>
  );
}

const inputBase =
  'ui-input min-w-0 max-w-full w-full min-h-11 px-3 py-2 text-base sm:text-sm text-[var(--text-primary)] placeholder:text-[var(--text-muted)]';

export function Input({ className, ...props }: React.ComponentPropsWithRef<'input'>) {
  return <input className={cn(inputBase, className)} {...props} />;
}

export function Select({ className, children, ...props }: React.SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <select className={cn(inputBase, 'cursor-pointer', className)} {...props}>
      {children}
    </select>
  );
}

export function Textarea({ className, ...props }: React.TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return <textarea className={cn(inputBase, 'min-h-[84px] resize-y', className)} {...props} />;
}

export function ProgressBar({
  value,
  color = 'var(--accent)',
  className,
}: {
  value: number;
  color?: string;
  className?: string;
}) {
  const pct = Math.min(100, Math.max(0, Number.isFinite(value) ? value : 0));
  return (
    <div
      className={cn(
        'ui-progress h-2 w-full overflow-hidden rounded-full bg-[var(--bg-elevated)]',
        className,
      )}
    >
      <div
        className="h-full rounded-full transition-all duration-300"
        style={{ width: `${pct}%`, backgroundColor: color }}
      />
    </div>
  );
}

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon: React.ReactNode;
  title: string;
  description: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="ui-empty flex flex-col items-center justify-center px-5 py-7 text-center">
      <div className="mb-3 flex h-11 w-11 items-center justify-center rounded-xl bg-[var(--accent-soft)] text-[var(--accent)]">
        {icon}
      </div>
      <h4 className="text-sm font-semibold text-[var(--text-primary)]">{title}</h4>
      <p className="mt-1 max-w-md text-xs text-[var(--text-secondary)]">{description}</p>
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  maxWidthClass = 'max-w-lg',
  placement = 'center',
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children: React.ReactNode;
  maxWidthClass?: string;
  placement?: 'center' | 'sheet';
}) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    if (!open) return;
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, [open]);

  if (!open) return null;

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={titleId}
      className={cn(
        'app-dialog fixed inset-0 m-auto w-[calc(100%-2rem)] overflow-hidden rounded-[1.35rem] border border-[var(--border-strong)] bg-[var(--bg-surface)] text-[var(--text-primary)] shadow-[var(--shadow-raised)]',
        placement === 'sheet' && 'dialog-sheet',
        maxWidthClass,
      )}
      onCancel={(event) => { event.preventDefault(); onClose(); }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className="flex max-h-[min(90dvh,52rem)] flex-col">
        <div className="dialog-title flex items-start justify-between gap-3 px-5 pt-4">
          <div>
            <h2 id={titleId} className="pt-1 text-lg font-extrabold tracking-tight">{title}</h2>
            {description && (
              <p className="mt-0.5 text-xs text-[var(--text-muted)]">{description}</p>
            )}
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close dialog"
            className="grid h-10 w-10 shrink-0 place-items-center rounded-xl text-[var(--text-secondary)] hover:bg-[var(--bg-elevated)] cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
        <div className="overflow-y-auto overscroll-contain px-5 pt-4 pb-[max(1rem,env(safe-area-inset-bottom))]">{children}</div>
      </div>
    </dialog>
  );
}

export function PageHeader({
  title,
  subtitle,
  actions,
}: {
  title: string;
  subtitle?: string;
  actions?: React.ReactNode;
}) {
  return (
    <div className="page-heading mb-5 flex flex-wrap items-center justify-between gap-3 sm:mb-7">
      <div className="min-w-0">
        <h1 className="text-[1.65rem] leading-tight tracking-[-0.035em] sm:text-[2rem] font-extrabold text-[var(--text-primary)]">
          {title}
        </h1>
        {subtitle && (
          <p className="mt-1 max-w-prose text-[0.875rem] leading-relaxed text-[var(--text-secondary)]">{subtitle}</p>
        )}
      </div>
      {actions && <div className="page-actions flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function KpiCard({
  label,
  value,
  subtext,
  tone = 'neutral',
  icon,
}: {
  label: string;
  value: string;
  subtext?: string;
  tone?: 'neutral' | 'success' | 'warning' | 'danger' | 'accent';
  icon?: React.ReactNode;
}) {
  const toneColor: Record<string, string> = {
    neutral: 'text-[var(--text-primary)]',
    success: 'text-[var(--success)]',
    warning: 'text-[var(--warning)]',
    danger: 'text-[var(--danger)]',
    accent: 'text-[var(--accent)]',
  };
  return (
    <Card className="kpi p-4">
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-medium text-[var(--text-secondary)]">{label}</span>
        {icon && <span className="text-[var(--text-muted)]">{icon}</span>}
      </div>
      <div className={cn('mt-2 break-words text-xl tracking-tight sm:text-2xl font-extrabold tabular-nums', toneColor[tone])}>
        {value}
      </div>
      {subtext && <p className="mt-1 text-xs leading-relaxed text-[var(--text-muted)]">{subtext}</p>}
    </Card>
  );
}
