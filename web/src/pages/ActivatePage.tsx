import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Alert, AuthCard, Button, ProblemAlert, TextField } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";

const schema = z.object({
  email: z.string().trim().min(1, "Escribe tu correo.").email("El correo no es válido."),
  code: z.string().trim().regex(/^\d{6}$/, "El código tiene 6 dígitos."),
});
type Values = z.infer<typeof schema>;

/** HU-SEC-001: activar la cuenta con el código de 6 dígitos que llegó al correo. */
export function ActivatePage() {
  usePageMeta({ title: "Activar la cuenta", noindex: true });
  const [params] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [resent, setResent] = useState(false);
  const {
    register,
    handleSubmit,
    setError,
    getValues,
    trigger,
    formState: { errors, isSubmitting },
  } = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { email: params.get("email") ?? "", code: "" } });

  const onSubmit = handleSubmit(async (body) => {
    setProblem(null);
    const { error } = await api.security.POST("/auth/activate", { body });
    if (error) {
      setProblem(applyProblem(problemOf(error), setError, ["email", "code"]));
      return;
    }
    navigate("/ingresar", { replace: true, state: { notice: "Tu cuenta quedó activa. Ya puedes ingresar." } });
  });

  const resend = async () => {
    if (!(await trigger("email"))) return;
    setProblem(null);
    const { error } = await api.security.POST("/auth/codes/resend", {
      body: { email: getValues("email"), purpose: "account_activation" },
    });
    if (error) setProblem(problemOf(error));
    else setResent(true);
  };

  const sent = (location.state as { sent?: boolean } | null)?.sent;

  return (
    <AuthCard title="Activar la cuenta" lead="Escribe el código de 6 dígitos que te llegó al correo." footer={<Link to="/ingresar">Volver a ingresar</Link>}>
      {sent && <Alert tone="success">Si el correo es nuevo, ya te enviamos el código. Vence en 15 minutos.</Alert>}
      {resent && <Alert tone="success">Te enviamos un código nuevo. El anterior ya no sirve.</Alert>}
      <ProblemAlert problem={problem} />
      <form onSubmit={onSubmit} noValidate>
        <TextField label="Correo" type="email" autoComplete="email" error={errors.email?.message} {...register("email")} />
        <TextField
          label="Código"
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={6}
          error={errors.code?.message}
          {...register("code")}
        />
        <Button type="submit" full disabled={isSubmitting}>
          {isSubmitting ? "Activando…" : "Activar"}
        </Button>
      </form>
      <p style={{ textAlign: "center", marginTop: "var(--space-4)" }}>
        <Button variant="ghost" onClick={resend}>
          Enviarme otro código
        </Button>
      </p>
    </AuthCard>
  );
}
