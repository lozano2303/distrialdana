import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link, useLocation, useNavigate } from "react-router";
import { z } from "zod";

import { problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Alert, AuthCard, Button, ProblemAlert, TextField } from "../components/ui";
import { GoogleSignIn } from "../session/GoogleSignIn";
import { useSession } from "../session/SessionProvider";
import { usePageMeta } from "../layout/usePageMeta";

const schema = z.object({
  email: z.string().trim().min(1, "Escribe tu correo.").email("El correo no es válido."),
  password: z.string().min(1, "Escribe tu contraseña."),
});
type Values = z.infer<typeof schema>;

/** HU-SEC-002: ingresar con correo y contraseña. Después vuelve a donde estaba. */
export function LoginPage() {
  usePageMeta({ title: "Ingresar", noindex: true });
  const { login } = useSession();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as { from?: string; notice?: string } | null;
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    getValues,
    formState: { errors, isSubmitting },
  } = useForm<Values>({ resolver: zodResolver(schema) });

  const onSubmit = handleSubmit(async ({ email, password }) => {
    setProblem(null);
    try {
      await login(email, password);
      navigate(state?.from ?? "/", { replace: true });
    } catch (error) {
      setProblem(applyProblem(problemOf(error), setError, ["email", "password"]));
    }
  });

  const needsActivation = problem?.code === "email_not_verified";

  return (
    <AuthCard
      title="Ingresar"
      lead="Con tu correo y tu contraseña."
      footer={
        <>
          ¿No tienes cuenta? <Link to="/registro">Regístrate</Link>
        </>
      }
    >
      {state?.notice && <Alert tone="success">{state.notice}</Alert>}
      <ProblemAlert problem={problem} />
      {needsActivation && (
        <p>
          <Link to={`/activar?email=${encodeURIComponent(getValues("email"))}`}>Activar mi cuenta con el código</Link>
        </p>
      )}
      <form onSubmit={onSubmit} noValidate>
        <TextField label="Correo" type="email" autoComplete="email" error={errors.email?.message} {...register("email")} />
        <TextField
          label="Contraseña"
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          {...register("password")}
        />
        <Button type="submit" full disabled={isSubmitting}>
          {isSubmitting ? "Ingresando…" : "Ingresar"}
        </Button>
      </form>
      <p style={{ textAlign: "center", marginTop: "var(--space-4)" }}>
        <Link to="/recuperar">¿Olvidaste tu contraseña?</Link>
      </p>
      <GoogleSignIn context="signin" />
    </AuthCard>
  );
}
