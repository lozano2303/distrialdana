import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";

import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Button, ProblemAlert, TextField } from "../components/ui";
import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";
import { describeMainInfoChange, useBusinessChanges, useReturnFocus } from "./businessChanges";
import { ChangeInReview, ChangeRejected } from "./ChangeNotice";
import { businessInfoSchema, type BusinessInfoValues } from "./contactSchema";
import { customerKeys, type MyRegistration } from "./queries";

/**
 * HU-CUS-005 CA1 a CA3 y CA5: lo que el cliente registró. Con el negocio aprobado, el teléfono y el correo cambian al
 * instante; la razón social y el nombre pasan a revisión, y el documento nunca se edita.
 */
export function BusinessInfo({ registration }: { registration: MyRegistration }) {
  const [editing, setEditing] = useState(false);
  const [message, setMessage] = useState("");
  const { container, returnFocus } = useReturnFocus<HTMLElement>();
  const change = (registration.changes ?? []).find((candidate) => candidate.changeType === "main_info");
  const inReview = change?.status === "in_review";

  const close = (text: string, focus: "button" | "notice" = "button") => {
    returnFocus(focus);
    setMessage(text);
    setEditing(false);
  };

  return (
    <section ref={container} className={styles.panel} aria-labelledby="business-info">
      <div className={styles.sectionHead}>
        <h2 id="business-info">Información principal</h2>
        {registration.status === "approved" && !editing && !inReview && (
          <Button
            variant="secondary"
            data-return-focus="button"
            onClick={() => {
              setMessage("");
              setEditing(true);
            }}
          >
            Editar
          </Button>
        )}
      </div>
      <dl className={styles.facts}>
        <dt>Documento</dt>
        <dd>
          {registration.documentType} {registration.taxId}
        </dd>
        {!editing && (
          <>
            <dt>Razón social</dt>
            <dd>{registration.legalName}</dd>
            <dt>Nombre</dt>
            <dd>{registration.businessName}</dd>
            <dt>Teléfono</dt>
            <dd>{registration.phone}</dd>
            <dt>Correo</dt>
            <dd>{registration.email}</dd>
          </>
        )}
      </dl>
      {editing && <InfoForm registration={registration} onSaved={setMessage} onClose={close} />}
      {!editing && inReview && change.mainInfo && (
        <ChangeInReview change={change} summary={describeMainInfoChange(registration, change.mainInfo)} onCancelled={close} />
      )}
      {!editing && change?.status === "rejected" && <ChangeRejected change={change} title="No aplicamos el cambio que pediste" />}
      {/* Siempre está en la página: así el lector de pantalla anuncia el mensaje cuando llega */}
      <p role="status" className={styles.saved}>
        {message}
      </p>
    </section>
  );
}

/** El teléfono y el correo quedan de una vez; el nombre y la razón social, en revisión. Solo envía lo que cambió. */
function InfoForm({
  registration,
  onSaved,
  onClose,
}: {
  registration: MyRegistration;
  onSaved: (message: string) => void;
  onClose: (message: string, focus?: "button" | "notice") => void;
}) {
  const queryClient = useQueryClient();
  const { request } = useBusinessChanges();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    setFocus,
    formState: { errors, isSubmitting },
  } = useForm<BusinessInfoValues>({
    resolver: zodResolver(businessInfoSchema),
    defaultValues: {
      legalName: registration.legalName ?? "",
      businessName: registration.businessName,
      phone: registration.phone ?? "",
      email: registration.email ?? "",
    },
  });

  useEffect(() => setFocus("legalName"), [setFocus]);

  const onSubmit = handleSubmit(async ({ legalName, businessName, phone, email }) => {
    setProblem(null);
    onSaved("");
    const contact = [phone !== registration.phone && "tu teléfono", email !== registration.email && "tu correo"].filter(Boolean);
    let saved = "";
    if (contact.length > 0) {
      const { data, error } = await api.customers.PUT("/me/business-registration/contact", { body: { phone, email } });
      if (!data) {
        setProblem(applyProblem(problemOf(error), setError, ["phone", "email"]));
        return;
      }
      queryClient.setQueryData(customerKeys.mine, data);
      saved = `Actualizamos ${contact.join(" y ")}.`;
    }

    const legalChanged = legalName !== registration.legalName;
    const nameChanged = businessName !== registration.businessName;
    if (legalChanged || nameChanged) {
      const failed = await request({ changeType: "main_info", mainInfo: { legalName, businessName } });
      if (failed) {
        // El contacto ya quedó: se dice, y al reintentar no se vuelve a enviar
        onSaved(saved);
        setProblem(failed);
        return;
      }
      const review =
        legalChanged && nameChanged
          ? "La razón social y el nombre quedaron en revisión."
          : legalChanged
            ? "La razón social quedó en revisión."
            : "El nombre quedó en revisión.";
      onClose([saved, review].filter(Boolean).join(" "), "notice");
      return;
    }
    onClose(saved);
  });

  return (
    <form onSubmit={onSubmit} noValidate aria-label="Información principal del negocio">
      <p className={panelStyles.muted}>El documento no se cambia aquí. Si está mal, escríbele a tu asesor.</p>
      <ProblemAlert problem={problem} />
      <TextField label="Razón social" hint="Se revisa antes de aplicarse." error={errors.legalName?.message} {...register("legalName")} />
      <TextField
        label="Nombre del negocio"
        hint="Se revisa antes de aplicarse."
        error={errors.businessName?.message}
        {...register("businessName")}
      />
      <div className={styles.row}>
        <TextField
          label="Teléfono del negocio"
          type="tel"
          autoComplete="tel"
          hint="Cambia de una vez."
          error={errors.phone?.message}
          {...register("phone")}
        />
        <TextField
          label="Correo del negocio"
          type="email"
          autoComplete="email"
          hint="Cambia de una vez. Es de contacto: el de ingresar se cambia en Seguridad."
          error={errors.email?.message}
          {...register("email")}
        />
      </div>
      <div className={styles.actions}>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? "Guardando…" : "Guardar"}
        </Button>
        <Button variant="ghost" onClick={() => onClose("")} disabled={isSubmitting}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}
