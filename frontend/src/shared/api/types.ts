export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
export interface ApiError {
  code: string;
  message: string;
  details: Record<string, unknown>;
  fieldErrors: Record<string, string>;
}
export class ApiErrorException extends Error {
  status: number;
  code: string;
  details: Record<string, unknown>;
  fieldErrors: Record<string, string>;
  constructor(
    status: number,
    code: string,
    message: string,
    details: Record<string, unknown> = {},
    fieldErrors: Record<string, string> = {},
  ) {
    super(message);
    this.name = 'ApiErrorException';
    this.status = status;
    this.code = code;
    this.details = details;
    this.fieldErrors = fieldErrors;
  }
}
