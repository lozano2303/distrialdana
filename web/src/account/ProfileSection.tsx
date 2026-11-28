import type { Problem, SecuritySchemas } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Alert, Button, ProblemAlert, SelectField, TextField } from "../components/ui";
import { useSession } from "../session/SessionProvider";
import { AccountSection, accountStyles as styles } from "./AccountPage";
import { accountKeys, useMyAccount } from "./queries";

const schema = z.object({
  firstName: z.string().trim().min(1, "Escribe tu nombre.").max(80, "Máximo 80 caracteres."),
  lastName: z.string().trim().min(1, "Escribe tu apellido.").max(80, "Máximo 80 caracteres."),
  documentType: z.enum(["", "CC", "CE", "NIT", "PP"]),
  documentNumber: z.string().trim().max(20, "Máximo 20 caracteres."),
  phone: z
    .string()
    .trim()
    .regex(/^(|\+?[0-9 ()-]{7,20})$/, "El teléfono no es válido."),
});
type Values = z.infer<typeof schema>;
type Me = SecuritySchemas["Me"];

const FIELDS = ["firstName", "lastName", "documentType", "documentNumber", "phone"] as const;
// Los nombres de 06-data/models/01-security.dbml (security.role)
const ROLE_LABEL: Record<string, string> = {
  admin: "Administrador",
  sales_advisor: "Asesor comercial",
  billing: "Facturación",
  merchandiser: "Mercaderista",
  treasury: "Tesorería",
  human_resources: "Recursos humanos",
  customer: "Cliente",
};

function toValues(me: Me): Values {
  return {
    firstName: me.firstName ?? "",
    lastName: me.lastName ?? "",
    documentType: me.documentType ?? "",
    documentNumber: me.documentNumber ?? "",
    phone: me.phone ?? "",
  };
}

/** Mis datos: nombre, documento y teléfono. Se guardan con If-Match para no pisar un cambio hecho en otro lado. */
export function ProfileSection() {
  const account = useMyAccount();
  return (
    <AccountSection title="Mis datos" lead="Así te ven los asesores y así sale en tus cotizaciones.">
      {account.isPending && <p>Cargando…</p>}
      {account.isError && <ProblemAlert problem={problemOf(account.error)} />}
      {account.data && <ProfileForm me={account.data.me} etag={account.data.etag} />}
    </AccountSection>
  );
}

function ProfileForm({ me, etag }: { me: Me; etag: string }) {
  const queryClient = useQueryClient();
  const { refreshMe } = useSession();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [notice, setNotice] = useState<{ tone: "success" | "info"; text: string } | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    reset,
    formState: { errors, isSubmitting, isDirty },
  } = useForm<Values>({ resolver: zodResolver(schema), defaultValues: toValues(me) });

  // Si la cuenta se vuelve a leer (por ejemplo tras un 412), el formulario muestra lo que hay ahora
  useEffect(() => reset(toValues(me)), [me, reset]);

  const onSubmit = handleSubmit(async (values) => {
    setProblem(null);
    setNotice(null);
    const { data, error, response } = await api.security.PATCH("/me/profile", {
      params: { header: { "If-Match": etag } },
      // "" borra el teléfono o el documento (07-api/contracts/01-security.yaml)
      body: values as SecuritySchemas["ProfileUpdate"],
    });
    if (!data) {
      const failure = problemOf(error);
      if (failure.status === 412) {
        await queryClient.invalidateQueries({ queryKey: accountKeys.me });
        setNotice({ tone: "info", text: "Tus datos cambiaron en otro lado mientras editabas. Ya los recargué: revísalos y guarda otra vez." });
        return;
      }
      setProblem(
        applyProblem(failure, setError, [...FIELDS], {
          document_incomplete: "documentNumber",
          invalid_document: "documentNumber",
          document_in_use: "documentNumber",
        }),
      );
      return;
    }
    queryClient.setQueryData(accountKeys.me, { me: data, etag: response.headers.get("ETag") ?? "" });
    await refreshMe();
    setNotice({ tone: "success", text: "Guardamos tus datos." });
  });

  return (
    <>
      <dl className={styles.readonly}>
        <dt>Correo</dt>
        <dd>{me.email}</dd>
        <dt>Tipo de cuenta</dt>
        <dd>{me.userType === "internal" ? "Interna" : "Cliente"}</dd>
        {me.roles.length > 0 && (
          <>
            <dt>Roles</dt>
            <dd>{me.roles.map((role) => ROLE_LABEL[role] ?? role).join(", ")}</dd>
          </>
        )}
      </dl>
      {notice && <Alert tone={notice.tone}>{notice.text}</Alert>}
      <ProblemAlert problem={problem} />
      <form className={styles.form} onSubmit={onSubmit} noValidate>
        <div className={styles.row}>
          <TextField label="Nombre" autoComplete="given-name" error={errors.firstName?.message} {...register("firstName")} />
          <TextField label="Apellido" autoComplete="family-name" error={errors.lastName?.message} {...register("lastName")} />
        </div>
        <div className={styles.row}>
          <SelectField label="Tipo de documento" error={errors.documentType?.message} {...register("documentType")}>
            <option value="">Sin documento</option>
            <option value="CC">Cédula de ciudadanía (CC)</option>
            <option value="CE">Cédula de extranjería (CE)</option>
            <option value="NIT">NIT</option>
            <option value="PP">Pasaporte (PP)</option>
          </SelectField>
          <TextField label="Número de documento" autoComplete="off" error={errors.documentNumber?.message} {...register("documentNumber")} />
        </div>
        <TextField
          label="Teléfono"
          type="tel"
          autoComplete="tel"
          hint="Opcional. Déjalo vacío para borrarlo."
          error={errors.phone?.message}
          {...register("phone")}
        />
        <div className={styles.actions}>
          <Button type="submit" disabled={isSubmitting || !isDirty}>
            {isSubmitting ? "Guardando…" : "Guardar los cambios"}
          </Button>
          {isDirty && (
            <Button variant="ghost" onClick={() => reset(toValues(me))}>
              Descartar
            </Button>
          )}
        </div>
      </form>
    </>
  );
}
