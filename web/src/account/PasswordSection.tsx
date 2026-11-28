import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem, PASSWORD_HINT } from "../components/forms";
import { Alert, Button, ProblemAlert, TextField } from "../components/ui";
import { useSession } from "../session/SessionProvider";
import { AccountSection, accountStyles as styles, GoogleOnlyNotice } from "./AccountPage";
import { accountKeys } from "./queries";

const LENGTH = "La contraseña debe tener entre 12 y 128 caracteres.";
const schema = z
  .object({
    currentPassword: z.string().min(1, "Escribe tu contraseña actual."),
    newPassword: z.string().min(12, LENGTH).max(128, LENGTH),
    confirmPassword: z.string(),
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    path: ["confirmPassword"],
    message: "Las dos contraseñas no coinciden.",
  });
type Values = z.infer<typeof schema>;

/** Cambiar la contraseña. El backend cierra las demás sesiones y avisa por correo. */
export function PasswordSection() {
  const { session } = useSession();
  const hasPassword = session.status === "authenticated" && session.me.hasPassword !== false;
  return (
    <AccountSection title="Contraseña" lead={hasPassword ? "Al cambiarla cerramos tus sesiones en los otros dispositivos." : undefined}>
      {hasPassword ? <PasswordForm /> : <GoogleOnlyNotice />}
    </AccountSection>
  );
}

function PasswordForm() {
  const queryClient = useQueryClient();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [done, setDone] = useState(false);
  const {
    register,
    handleSubmit,
    setError,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<Values>({ resolver: zodResolver(schema) });

  const onSubmit = handleSubmit(async ({ currentPassword, newPassword }) => {
    setProblem(null);
    setDone(false);
    const { error } = await api.security.POST("/me/password", { body: { currentPassword, newPassword } });
    if (error) {
      setProblem(
        applyProblem(problemOf(error), setError, ["currentPassword", "newPassword"], {
          invalid_current_password: "currentPassword",
          password_recently_used: "newPassword",
        }),
      );
      return;
    }
    reset();
    setDone(true);
    await queryClient.invalidateQueries({ queryKey: accountKeys.sessions });
  });

  return (
    <>
      {done && <Alert tone="success">Listo, tu contraseña cambió. Cerramos tus otras sesiones y te avisamos por correo.</Alert>}
      <ProblemAlert problem={problem} />
      <form className={styles.form} onSubmit={onSubmit} noValidate>
        <TextField
          label="Contraseña actual"
          type="password"
          autoComplete="current-password"
          error={errors.currentPassword?.message}
          {...register("currentPassword")}
        />
        <TextField
          label="Contraseña nueva"
          type="password"
          autoComplete="new-password"
          hint={`${PASSWORD_HINT} No puede ser una de tus últimas 5.`}
          error={errors.newPassword?.message}
          {...register("newPassword")}
        />
        <TextField
          label="Repite la contraseña nueva"
          type="password"
          autoComplete="new-password"
          error={errors.confirmPassword?.message}
          {...register("confirmPassword")}
        />
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? "Cambiando…" : "Cambiar la contraseña"}
        </Button>
      </form>
    </>
  );
}
