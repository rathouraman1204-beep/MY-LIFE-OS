export type ErrorCode =
  | 'UNAUTHORIZED'
  | 'FORBIDDEN'
  | 'OWNER_ACCESS_RESTRICTED'
  | 'VALIDATION_ERROR'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'DUPLICATE_EVENT'
  | 'RATE_LIMITED'
  | 'AI_BUDGET_EXHAUSTED'
  | 'AI_EMERGENCY_DISABLED'
  | 'CONFIRMATION_REQUIRED'
  | 'INVALID_WEBHOOK_SIGNATURE'
  | 'STORAGE_POLICY_VIOLATION'
  | 'INTERNAL_ERROR';

export class ApiError extends Error {
  public readonly status: number;
  public readonly code: ErrorCode;
  public readonly details?: Record<string, unknown>;

  constructor(
    status: number,
    code: ErrorCode,
    message: string,
    details?: Record<string, unknown>,
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export function toErrorResponse(err: unknown, requestId: string): {
  status: number;
  body: {
    ok: false;
    error: {
      code: ErrorCode;
      message: string;
      details?: Record<string, unknown>;
      requestId: string;
    };
  };
} {
  if (err instanceof ApiError) {
    return {
      status: err.status,
      body: {
        ok: false,
        error: {
          code: err.code,
          message: err.message,
          details: err.details,
          requestId,
        },
      },
    };
  }
  return {
    status: 500,
    body: {
      ok: false,
      error: {
        code: 'INTERNAL_ERROR',
        message: 'An unexpected server error occurred.',
        requestId,
      },
    },
  };
}
