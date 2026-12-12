import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { useForm } from "react-hook-form";

import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Button, ProblemAlert, TextField } from "../components/ui";
import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";
import { contactSchema, type ContactValues } from "./contactSchema";
import { customerKeys, type MyRegistration } from "./queries";

/**
 * HU-CUS-005 CA1, CA2 y CA5: lo que el cliente registró. Con el negocio aprobado, el teléfono y el correo cambian al
 * instante en el mismo lugar; el documento nunca se edita.
 */
export function BusinessInfo({ registration }: { registration: MyRegistration }) {
  const [editing, setEditing] = useState(false);
  const [message, setMessage] = useState("");
  const section = useRef<HTMLElement>(null);
  const returning = useRef(false);

  // Al cerrar el formulario, el foco vuelve al botón que lo abrió
  useEffect(() => {
    if (!editing && returning.current) {
      returning.current = false;
      section.current?.querySelector<HTMLButtonElement>("button")?.focus();
    }
  }, [editing]);

  const close = (text: string) => {
    returning.current = true;
    setMessage(text);
    setEditing(false);
  };

  return (
    <section ref={section} className={styles.panel} aria-labelledby="business-info">
      <div className={styles.sectionHead}>
        <h2 id="business-info">Información principal</h2>
        {registration.status === "approved" && !editing && (
          <Button
            variant="secondary"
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
        <dt>Razón social</dt>
        <dd>{registration.legalName}</dd>
        <dt>Nombre</dt>
        <dd>{registration.businessName}</dd>
        {!editing && (
          <>
            <dt>Teléfono</dt>
            <dd>{registration.phone}</dd>
            <dt>Correo</dt>
            <dd>{registration.email}</dd>
          </>
        )}
      </dl>
      {editing && <ContactForm registration={registration} onClose={close} />}
      {/* Siempre está en la página: así el lector de pantalla anuncia el mensaje cuando llega */}
      <p role="status" className={styles.saved}>
        {message}
      </p>
    </section>
  );
}

function ContactForm({ registration, onClose }: { registration: MyRegistration; onClose: (message: string) => void }) {
  const queryClient = useQueryClient();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    setFocus,
    formState: { errors, isSubmitting },
  } = useForm<ContactValues>({
    resolver: zodResolver(contactSchema),
    defaultValues: { phone: registration.phone ?? "", email: registration.email ?? "" },
  });

  useEffect(() => setFocus("phone"), [setFocus]);

  const onSubmit = handleSubmit(async (values) => {
    setProblem(null);
    const changed = [
      values.phone !== registration.phone && "tu teléfono",
      values.email !== registration.email && "tu correo",
    ].filter(Boolean);
    if (changed.length === 0) {
      onClose("");
      return;
    }
    const { data, error } = await api.customers.PUT("/me/business-registration/contact", { body: values });
    if (!data) {
      setProblem(applyProblem(problemOf(error), setError, ["phone", "email"]));
      return;
    }
    queryClient.setQueryData(customerKeys.mine, data);
    onClose(`Actualizamos ${changed.join(" y ")}.`);
  });

  return (
    <form onSubmit={onSubmit} noValidate aria-label="Teléfono y correo del negocio">
      <p className={panelStyles.muted}>Para cambiar el documento, la razón social o el nombre, escríbele a tu asesor.</p>
      <ProblemAlert problem={problem} />
      <div className={styles.row}>
        <TextField label="Teléfono del negocio" type="tel" autoComplete="tel" error={errors.phone?.message} {...register("phone")} />
        <TextField
          label="Correo del negocio"
          type="email"
          autoComplete="email"
          hint="Es de contacto. El de ingresar se cambia en Seguridad."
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
