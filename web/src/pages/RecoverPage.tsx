import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link, useNavigate } from "react-router";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem, PASSWORD_HINT } from "../components/forms";
import { Alert, AuthCard, Button, ProblemAlert, TextField } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";

const emailSchema = z.object({
  email: z.string().trim().min(1, "Escribe tu correo.").email("El correo no es válido."),
});
const confirmSchema = z.object({
  code: z.string().trim().regex(/^\d{6}$/, "El código tiene 6 dígitos."),
  newPassword: z.string().min(12, "La contraseña debe tener entre 12 y 128 caracteres.").max(128, "La contraseña debe tener entre 12 y 128 caracteres."),
});

/** HU-SEC-003: recuperar la contraseña con un código al correo. Al cambiarla se cierran todas las sesiones. */
export function RecoverPage() {
  usePageMeta({ title: "Recuperar la contraseña", noindex: true });
  const [email, setEmail] = useState<string | null>(null);
  return email ? <ConfirmStep email={email} onRestart={() => setEmail(null)} /> : <EmailStep onSent={setEmail} />;
}

function EmailStep({ onSent }: { onSent: (email: string) => void }) {
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<z.infer<typeof emailSchema>>({ resolver: zodResolver(emailSchema) });

  const onSubmit = handleSubmit(async ({ email }) => {
    setProblem(null);
    const { error } = await api.security.POST("/auth/password-reset", { body: { email } });
    if (error) setProblem(problemOf(error));
    else onSent(email);
  });

  return (
    <AuthCard title="Recuperar la contraseña" lead="Te enviamos un código al correo de tu cuenta." footer={<Link to="/ingresar">Volver a ingresar</Link>}>
      <ProblemAlert problem={problem} />
      <form onSubmit={onSubmit} noValidate>
        <TextField label="Correo" type="email" autoComplete="email" error={errors.email?.message} {...register("email")} />
        <Button type="submit" full disabled={isSubmitting}>
          {isSubmitting ? "Enviando…" : "Enviar el código"}
        </Button>
      </form>
    </AuthCard>
  );
}

function ConfirmStep({ email, onRestart }: { email: string; onRestart: () => void }) {
  const navigate = useNavigate();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<z.infer<typeof confirmSchema>>({ resolver: zodResolver(confirmSchema) });

  const onSubmit = handleSubmit(async ({ code, newPassword }) => {
    setProblem(null);
    const { error } = await api.security.POST("/auth/password-reset/confirm", {
      body: { email, code, newPassword },
    });
    if (error) {
      setProblem(applyProblem(problemOf(error), setError, ["code", "newPassword"]));
      return;
    }
    navigate("/ingresar", { replace: true, state: { notice: "Tu contraseña cambió. Ingresa con la nueva." } });
  });

  return (
    <AuthCard title="Nueva contraseña" footer={<Button variant="ghost" onClick={onRestart}>Usar otro correo</Button>}>
      <Alert tone="info">Si {email} tiene cuenta, ya le llegó un código. Vence en 15 minutos.</Alert>
      <ProblemAlert problem={problem} />
      <form onSubmit={onSubmit} noValidate>
        <TextField label="Código" inputMode="numeric" autoComplete="one-time-code" maxLength={6} error={errors.code?.message} {...register("code")} />
        <TextField
          label="Contraseña nueva"
          type="password"
          autoComplete="new-password"
          hint={PASSWORD_HINT}
          error={errors.newPassword?.message}
          {...register("newPassword")}
        />
        <Button type="submit" full disabled={isSubmitting}>
          {isSubmitting ? "Guardando…" : "Cambiar la contraseña"}
        </Button>
      </form>
    </AuthCard>
  );
}
