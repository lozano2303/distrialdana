import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useFieldArray, useForm } from "react-hook-form";
import { Link } from "react-router";
import { z } from "zod";

import { formatDate } from "../account/queries";
import { api, problemOf } from "../api/api";
import { applyProblem } from "../components/forms";
import { Alert, Button, ProblemAlert, SelectField, TextField } from "../components/ui";
import { MunicipalitySearch, municipalityLabel } from "../panel/locations/MunicipalitySearch";
import { panelStyles } from "../panel/PanelLayout";
import styles from "./Business.module.css";
import { customerKeys, STATUS_LABEL, useCoverageNames, useMyRegistration, type MyRegistration, type RegistrationStatus } from "./queries";

const branchSchema = z.object({
  address: z.string().trim().min(1, "Escribe la dirección.").max(200, "Máximo 200 caracteres."),
  neighborhood: z.string().trim().max(60, "Máximo 60 caracteres."),
  municipalityId: z.number({ message: "Busca y elige el municipio." }).int().positive("Busca y elige el municipio."),
  municipalityName: z.string(),
  latitude: z.number().nullable(),
  longitude: z.number().nullable(),
});

const schema = z.object({
  documentType: z.enum(["NIT", "CC", "CE"]),
  taxId: z
    .string()
    .trim()
    .min(5, "Escribe el número completo.")
    .max(20, "Máximo 20 caracteres.")
    .regex(/^[0-9A-Za-z.\- ]+$/, "Solo números, puntos y guion."),
  legalName: z.string().trim().min(1, "Escribe la razón social o tu nombre completo.").max(150, "Máximo 150 caracteres."),
  businessName: z.string().trim().min(1, "Escribe el nombre del negocio.").max(150, "Máximo 150 caracteres."),
  phone: z
    .string()
    .trim()
    .regex(/^\+?[0-9 ()-]{7,30}$/, "El teléfono no es válido."),
  email: z.email("El correo no es válido.").max(254, "Máximo 254 caracteres."),
  branches: z.array(branchSchema).min(1, "Agrega al menos una sucursal."),
});
type Values = z.infer<typeof schema>;

const FIELDS = ["documentType", "taxId", "legalName", "businessName", "phone", "email"] as const;

const emptyBranch = (): Values["branches"][number] => ({
  address: "",
  neighborhood: "",
  municipalityId: 0,
  municipalityName: "",
  latitude: null,
  longitude: null,
});

export function statusBadge(status: RegistrationStatus) {
  const tone = status === "approved" ? panelStyles.active : status === "rejected" || status === "revoked" ? panelStyles.warn : panelStyles.neutral;
  return <span className={`${panelStyles.badge} ${tone}`}>{STATUS_LABEL[status]}</span>;
}

/**
 * HU-CUS-002 CA1 a CA4 y CA10: el cliente registra su negocio desde cero. Nunca ve nada del ERP: escribir un NIT no
 * dice si existe ni si ya tiene cuenta. Mientras lo revisan puede pedir la verificación rápida.
 */
export function MyBusinessPage() {
  const registration = useMyRegistration();
  const [editing, setEditing] = useState(false);

  const closed = registration.data && (registration.data.status === "rejected" || registration.data.status === "revoked");
  return (
    <div className={styles.page}>
      {/* Va dentro de Mi cuenta, que ya tiene el título de la página */}
      <h2>Mi negocio</h2>
      {registration.isPending && <p>Cargando…</p>}
      {registration.isError && <ProblemAlert problem={problemOf(registration.error)} />}
      {registration.data === null && (
        <>
          <p className={styles.lead}>
            Registra tu negocio para poder armar el carrito y pedir cotizaciones. Un asesor lo revisa y te avisamos
            cuando esté listo.
          </p>
          <RegistrationForm />
        </>
      )}
      {registration.data && (
        <>
          <RegistrationStatusPanel registration={registration.data} />
          {closed && !editing && (
            <Button onClick={() => setEditing(true)}>Registrar mi negocio otra vez</Button>
          )}
          {closed && editing && <RegistrationForm />}
        </>
      )}
    </div>
  );
}

function RegistrationStatusPanel({ registration }: { registration: MyRegistration }) {
  const queryClient = useQueryClient();
  const names = useCoverageNames();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [asking, setAsking] = useState(false);
  const waiting = registration.status === "pending" || registration.status === "new_customer";

  const askQuickReview = async () => {
    setProblem(null);
    setAsking(true);
    const { error, response } = await api.customers.POST("/me/business-registration/quick-review");
    setAsking(false);
    if (!response.ok) {
      setProblem(problemOf(error));
      return;
    }
    await queryClient.invalidateQueries({ queryKey: customerKeys.mine });
  };

  return (
    <section className={styles.panel} aria-labelledby="business-status">
      <div className={styles.status}>
        <h2 id="business-status">{registration.businessName}</h2>
        {statusBadge(registration.status)}
      </div>
      <p className={styles.lead}>Lo enviaste el {formatDate(registration.createdAt)}</p>

      {waiting && (
        <>
          <p>
            Estamos revisando tu negocio. Mientras tanto puedes ver el <Link to="/catalogo">catálogo</Link>; armar el
            carrito se habilita cuando lo aprobemos.
          </p>
          {registration.quickReviewRequested ? (
            <Alert tone="info">Pediste la verificación rápida: tu solicitud pasó de primera en la lista.</Alert>
          ) : (
            <div className={styles.actions}>
              <Button onClick={askQuickReview} disabled={asking}>
                {asking ? "Pidiendo…" : "Pedir verificación rápida"}
              </Button>
              <span className={panelStyles.muted}>Úsala si necesitas comprar ya: tu solicitud pasa de primera.</span>
            </div>
          )}
        </>
      )}
      {registration.status === "approved" && registration.branches.every((branch) => branch.disabled) && (
        <Alert tone="info" title="No tienes sucursales habilitadas">
          Por ahora no puedes pedir. Escríbele a tu asesor.
        </Alert>
      )}
      {registration.status === "approved" && registration.branches.some((branch) => !branch.disabled) && (
        <Alert tone="success" title="Tu negocio está aprobado">
          Ya puedes armar tu carrito y pedir cotizaciones desde el <Link to="/catalogo">catálogo</Link>.
        </Alert>
      )}
      {(registration.status === "rejected" || registration.status === "revoked") && (
        <Alert tone="error" title={registration.status === "revoked" ? "Retiramos la aprobación" : "No pudimos aprobarlo"}>
          {registration.reviewNote}
        </Alert>
      )}
      <ProblemAlert problem={problem} />

      <h3>Sucursales</h3>
      <ul>
        {/* Las deshabilitadas, al final */}
        {[...registration.branches].sort((a, b) => Number(a.disabled ?? false) - Number(b.disabled ?? false)).map((branch) => (
          <li key={branch.branchId} className={branch.disabled ? panelStyles.muted : undefined}>
            {branch.address}
            {branch.neighborhood ? `, ${branch.neighborhood}` : ""} —{" "}
            {names.data?.municipalities.get(branch.municipalityId) ?? `Municipio ${branch.municipalityId}`}
            {branch.disabled && (
              <>
                {" "}
                <span className={`${panelStyles.badge} ${panelStyles.neutral}`}>Deshabilitada</span>
                <span> Motivo: {branch.disabledReason}</span>
              </>
            )}
            {registration.status === "approved" && !branch.canReserve && !branch.disabled && (
              <span className={panelStyles.muted}> (por ahora no puede reservar; pregúntale a tu asesor)</span>
            )}
          </li>
        ))}
      </ul>
      {registration.status === "approved" && <p className={panelStyles.muted}>¿Cerraste una sucursal? Escríbele a tu asesor.</p>}
    </section>
  );
}

function RegistrationForm() {
  const queryClient = useQueryClient();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    control,
    handleSubmit,
    setError,
    setValue,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { documentType: "NIT", taxId: "", legalName: "", businessName: "", phone: "", email: "", branches: [emptyBranch()] },
  });
  const branches = useFieldArray({ control, name: "branches" });

  const onSubmit = handleSubmit(async (values) => {
    setProblem(null);
    const { data, error } = await api.customers.POST("/me/business-registration", {
      body: {
        documentType: values.documentType,
        taxId: values.taxId,
        legalName: values.legalName,
        businessName: values.businessName,
        phone: values.phone,
        email: values.email,
        branches: values.branches.map((branch) => ({
          address: branch.address,
          neighborhood: branch.neighborhood || null,
          municipalityId: branch.municipalityId,
          latitude: branch.latitude,
          longitude: branch.longitude,
        })),
      },
    });
    if (!data) {
      setProblem(applyProblem(problemOf(error), setError, [...FIELDS]));
      return;
    }
    queryClient.setQueryData(customerKeys.mine, data);
  });

  return (
    <form className={styles.panel} onSubmit={onSubmit} noValidate aria-labelledby="business-form">
      <h2 id="business-form">Datos del negocio</h2>
      <ProblemAlert problem={problem} />
      <div className={styles.row}>
        <SelectField label="Tipo de documento" error={errors.documentType?.message} {...register("documentType")}>
          <option value="NIT">NIT</option>
          <option value="CC">Cédula de ciudadanía (CC)</option>
          <option value="CE">Cédula de extranjería (CE)</option>
        </SelectField>
        <TextField label="Número de documento" autoComplete="off" inputMode="numeric" error={errors.taxId?.message} {...register("taxId")} />
      </div>
      <TextField
        label="Razón social"
        hint="Como aparece en el RUT. Si eres persona natural, tu nombre completo."
        error={errors.legalName?.message}
        {...register("legalName")}
      />
      <TextField label="Nombre del negocio" hint="Como lo conocen tus clientes." error={errors.businessName?.message} {...register("businessName")} />
      <div className={styles.row}>
        <TextField label="Teléfono del negocio" type="tel" autoComplete="tel" error={errors.phone?.message} {...register("phone")} />
        <TextField label="Correo del negocio" type="email" autoComplete="email" error={errors.email?.message} {...register("email")} />
      </div>

      <h3>Sucursales</h3>
      {branches.fields.map((field, index) => (
        <BranchFields
          key={field.id}
          index={index}
          register={register}
          errors={errors.branches?.[index]}
          municipalityName={watch(`branches.${index}.municipalityName`)}
          latitude={watch(`branches.${index}.latitude`)}
          onMunicipality={(id, name) => {
            setValue(`branches.${index}.municipalityId`, id, { shouldValidate: true });
            setValue(`branches.${index}.municipalityName`, name);
          }}
          onLocation={(latitude, longitude) => {
            setValue(`branches.${index}.latitude`, latitude);
            setValue(`branches.${index}.longitude`, longitude);
          }}
          onRemove={branches.fields.length > 1 ? () => branches.remove(index) : undefined}
        />
      ))}
      <div className={styles.actions}>
        <Button variant="secondary" onClick={() => branches.append(emptyBranch())}>
          Agregar otra sucursal
        </Button>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? "Enviando…" : "Enviar para revisión"}
        </Button>
      </div>
    </form>
  );
}

type BranchProps = {
  index: number;
  register: ReturnType<typeof useForm<Values>>["register"];
  errors?: { address?: { message?: string }; neighborhood?: { message?: string }; municipalityId?: { message?: string } };
  municipalityName: string;
  latitude: number | null;
  onMunicipality: (id: number, name: string) => void;
  onLocation: (latitude: number, longitude: number) => void;
  onRemove?: () => void;
};

/** Una sucursal: dirección, municipio y, si está en el negocio con el celular, la ubicación del GPS (CA3). */
function BranchFields({ index, register, errors, municipalityName, latitude, onMunicipality, onLocation, onRemove }: BranchProps) {
  const [gps, setGps] = useState<string | null>(null);

  const locate = () => {
    if (!("geolocation" in navigator)) {
      setGps("Este equipo no tiene ubicación.");
      return;
    }
    setGps("Buscando la ubicación…");
    navigator.geolocation.getCurrentPosition(
      (position) => {
        onLocation(Number(position.coords.latitude.toFixed(6)), Number(position.coords.longitude.toFixed(6)));
        setGps("Guardamos la ubicación de este punto.");
      },
      () => setGps("No pudimos tomar la ubicación. Revisa el permiso del navegador o sigue sin ella."),
      { enableHighAccuracy: true, timeout: 15_000 },
    );
  };

  return (
    <fieldset className={styles.branch}>
      <legend>Sucursal {index + 1}</legend>
      <TextField label="Dirección" autoComplete="street-address" error={errors?.address?.message} {...register(`branches.${index}.address`)} />
      <TextField label="Barrio" hint="Opcional." error={errors?.neighborhood?.message} {...register(`branches.${index}.neighborhood`)} />
      {municipalityName ? (
        <div className={styles.chosen}>
          <span>
            Municipio: <strong>{municipalityName}</strong>
          </span>
          <Button variant="ghost" onClick={() => onMunicipality(0, "")}>
            Cambiar
          </Button>
        </div>
      ) : (
        <>
          <MunicipalitySearch
            label={`Municipio de la sucursal ${index + 1}`}
            renderItem={(municipality) => (
              <div className={panelStyles.resultRow}>
                <span>{municipalityLabel(municipality)}</span>
                <Button
                  variant="secondary"
                  aria-label={`Elegir ${municipalityLabel(municipality)}`}
                  onClick={() => onMunicipality(municipality.municipalityId, municipalityLabel(municipality))}
                >
                  Elegir
                </Button>
              </div>
            )}
          />
          {errors?.municipalityId?.message && <p className={styles.fieldError}>{errors.municipalityId.message}</p>}
        </>
      )}
      <div className={styles.actions}>
        <Button variant="secondary" onClick={locate}>
          {latitude === null ? "Usar la ubicación de este celular" : "Tomar la ubicación otra vez"}
        </Button>
        {onRemove && (
          <Button variant="ghost" onClick={onRemove}>
            Quitar esta sucursal
          </Button>
        )}
      </div>
      {gps && (
        <p className={panelStyles.muted} role="status">
          {gps}
        </p>
      )}
    </fieldset>
  );
}
