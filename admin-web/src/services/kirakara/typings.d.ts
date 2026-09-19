declare namespace API {
  type ApiErrorResponse = {
    timestamp?: string;
    status?: number;
    code?: string;
    message?: string;
    path?: string;
    violations?: FieldViolation[];
  };

  type FieldViolation = {
    field?: string;
    message?: string;
  };

  type SystemStatusResponse = {
    service?: string;
    status?: string;
    time?: string;
  };
}
