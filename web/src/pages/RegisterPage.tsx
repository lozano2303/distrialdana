import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link, useNavigate } from "react-router";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem, PASSWORD_HINT } from "../components/forms";
import { AuthCard, Button, checkClass, ProblemAlert, TextField } from "../components/ui";

const schema = z.object({
  firstName: z.string().trim().min(1, "Escribe tu nombre.").max(80, "Máximo 80 caracteres."),
  lastName: z.string().trim().min(1, "Escribe tu apellido.").max(80, "Máximo 80 caracteres."),
  email: z.string().trim().min(1, "Escribe tu correo.").email("El correo no es válido.").max(254),
  password: z.string().min(12, "La contraseña debe tener entre 12 y 128 caracteres.").max(128, "La contraseña debe tener entre 12 y 128 caracteres."),
  accepted: z.literal(true, { message: "Acepta la política de datos y los términos para continuar." }),
});
type Values = z.input<typeof schema>;

/** HU-SEC-001: crear la cuenta. Llega un código al correo para activarla. */
export function RegisterPage() {
  const navigate = useNavigate();
  const [problem, setProblem] = useState<Problem | null>(null);
  const documents = useQuery({
    queryKey: ["legal-documents"],
    queryFn: async () => {
      const { data, error } = await api.security.GET("/legal-documents/current");
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm<Values>({ resolver: zodResolver(schema) });

  const onSubmit = handleSubmit(async ({ firstName, lastName, email, password }) => {
    setProblem(null);
    const { error } = await api.security.POST("/auth/register", {
      body: {
        firstName,
        lastName,
        email,
        password,
        acceptedDocumentIds: (documents.data ?? []).map((d) => d.legalDocumentId),
      },
    });
    if (error) {
      setProblem(applyProblem(problemOf(error), setError, ["firstName", "lastName", "email", "password"]));
      return;
    }
    navigate(`/activar?email=${encodeURIComponent(email)}`, { state: { sent: true } });
  });

  return (
    <AuthCard
      title="Crear cuenta"
      lead="Para cotizar y hacer pedidos."
      footer={
        <>
          ¿Ya tienes cuenta? <Link to="/ingresar">Ingresa</Link>
        </>
      }
    >
      <ProblemAlert problem={problem ?? (documents.isError ? problemOf(documents.error) : null)} />
      <form onSubmit={onSubmit} noValidate>
        <TextField label="Nombre" autoComplete="given-name" error={errors.firstName?.message} {...register("firstName")} />
        <TextField label="Apellido" autoComplete="family-name" error={errors.lastName?.message} {...register("lastName")} />
        <TextField label="Correo" type="email" autoComplete="email" error={errors.email?.message} {...register("email")} />
        <TextField
          label="Contraseña"
          type="password"
          autoComplete="new-password"
          hint={PASSWORD_HINT}
          error={errors.password?.message}
          {...register("password")}
        />
        <label className={checkClass}>
          <input type="checkbox" {...register("accepted")} aria-invalid={errors.accepted ? true : undefined} />
          <span>
            Acepto{" "}
            {(documents.data ?? []).map((d, i, all) => (
              <span key={d.legalDocumentId}>
                <a href={d.contentUrl} target="_blank" rel="noreferrer">
                  {d.title}
                </a>
                {i < all.length - 2 ? ", " : i === all.length - 2 ? " y " : ""}
              </span>
            ))}
            {documents.isPending && "los documentos legales"}.
          </span>
        </label>
        {errors.accepted && (
          <p role="alert" style={{ color: "var(--color-error)", marginTop: 0 }}>
            {errors.accepted.message}
          </p>
        )}
        <Button type="submit" full disabled={isSubmitting || !documents.data}>
          {isSubmitting ? "Creando…" : "Crear cuenta"}
        </Button>
      </form>
    </AuthCard>
  );
}
