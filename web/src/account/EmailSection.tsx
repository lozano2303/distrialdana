import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Alert, Button, ProblemAlert, TextField } from "../components/ui";
import { useSession } from "../session/SessionProvider";
import { AccountSection, accountStyles as styles } from "./AccountPage";
import { accountKeys } from "./queries";

const requestSchema = z.object({
  newEmail: z.string().trim().min(1, "Escribe el correo nuevo.").email("El correo no es válido.").max(254, "Máximo 254 caracteres."),
  password: z.string().min(1, "Escribe tu contraseña."),
});
const confirmSchema = z.object({
  code: z.string().trim().regex(/^\d{6}$/, "El código tiene 6 dígitos."),
});

/** Cambiar el correo en dos pasos: el correo nuevo con la contraseña, y el código que llega a ese correo. */
export function EmailSection() {
  const { session } = useSession();
  const [pending, setPending] = useState<string | null>(null);
  const [changed, setChanged] = useState<string | null>(null);
  if (session.status !== "authenticated") return null;
  const { me } = session;

  return (
    <AccountSection title="Correo" lead={`Hoy entras con ${me.email}.`}>
      {changed && <Alert tone="success">Listo, tu correo ahora es {changed}. Le avisamos al anterior.</Alert>}
      {me.hasPassword === false ? (
        // La explicación ya está arriba, en Contraseña
        <p className={styles.sectionLead}>Para cambiarlo también necesitas una contraseña.</p>
      ) : pending ? (
        <ConfirmStep
          email={pending}
          onBack={() => setPending(null)}
          onDone={() => {
            setChanged(pending);
            setPending(null);
          }}
        />
      ) : (
        <RequestStep
          onSent={(email) => {
            setChanged(null);
            setPending(email);
          }}
        />
      )}
    </AccountSection>
  );
}

function RequestStep({ onSent }: { onSent: (email: string) => void }) {
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<z.infer<typeof requestSchema>>({ resolver: zodResolver(requestSchema) });

  const onSubmit = handleSubmit(async ({ newEmail, password }) => {
    setProblem(null);
    const { error } = await api.security.POST("/me/email", { body: { newEmail, password } });
    if (error) {
      setProblem(
        applyProblem(problemOf(error), setError, ["newEmail", "password"], {
          same_email: "newEmail",
          invalid_current_password: "password",
        }),
      );
      return;
    }
    onSent(newEmail);
  });

  return (
    <>
      <ProblemAlert problem={problem} />
      <form className={styles.form} onSubmit={onSubmit} noValidate>
        <TextField label="Correo nuevo" type="email" autoComplete="email" error={errors.newEmail?.message} {...register("newEmail")} />
        <TextField
          label="Tu contraseña"
          type="password"
          autoComplete="current-password"
          hint="La pedimos para confirmar que eres tú."
          error={errors.password?.message}
          {...register("password")}
        />
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? "Enviando…" : "Enviar el código"}
        </Button>
      </form>
    </>
  );
}

function ConfirmStep({ email, onBack, onDone }: { email: string; onBack: () => void; onDone: () => void }) {
  const queryClient = useQueryClient();
  const { refreshMe } = useSession();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<z.infer<typeof confirmSchema>>({ resolver: zodResolver(confirmSchema) });

  const onSubmit = handleSubmit(async ({ code }) => {
    setProblem(null);
    const { error } = await api.security.POST("/me/email/confirm", { body: { code } });
    if (error) {
      setProblem(applyProblem(problemOf(error), setError, ["code"], { invalid_code: "code" }));
      return;
    }
    await Promise.all([refreshMe(), queryClient.invalidateQueries({ queryKey: accountKeys.me })]);
    onDone();
  });

  return (
    <>
      {/* Si el correo ya tiene cuenta, la API responde igual y allá llega un aviso sin código */}
      <Alert tone="info">Si {email} no tiene otra cuenta, le llegó un código de 6 dígitos. Vence en 15 minutos.</Alert>
      <ProblemAlert problem={problem} />
      <form className={styles.form} onSubmit={onSubmit} noValidate>
        <TextField label="Código" inputMode="numeric" autoComplete="one-time-code" maxLength={6} error={errors.code?.message} {...register("code")} />
        <div className={styles.actions}>
          <Button type="submit" disabled={isSubmitting}>
            {isSubmitting ? "Confirmando…" : "Confirmar el correo"}
          </Button>
          <Button variant="ghost" onClick={onBack}>
            Usar otro correo
          </Button>
        </div>
      </form>
    </>
  );
}
