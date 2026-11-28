import type { Problem } from "@distrialdana/api-client";
import type { FieldValues, Path, UseFormSetError } from "react-hook-form";

/**
 * Pone en cada campo el error que mandó la API (Problem Details con errors[].field). Devuelve el problema si queda
 * algo que mostrar arriba del formulario, o null si todo quedó en los campos.
 */
export function applyProblem<T extends FieldValues>(
  problem: Problem,
  setError: UseFormSetError<T>,
  fields: Path<T>[],
  byCode: Partial<Record<string, Path<T>>> = {},
): Problem | null {
  // Errores de negocio sin campo (invalid_current_password, same_email…) que sí se refieren a uno del formulario
  const field = byCode[problem.code];
  if (field) {
    setError(field, { type: "server", message: problem.detail ?? problem.title });
    return null;
  }
  const left = (problem.errors ?? []).filter((error) => {
    if ((fields as string[]).includes(error.field)) {
      setError(error.field as Path<T>, { type: "server", message: error.message });
      return false;
    }
    return true;
  });
  return problem.errors && left.length === 0 ? null : problem;
}

export const PASSWORD_HINT = "Entre 12 y 128 caracteres. Una frase larga es más segura y fácil de recordar.";
