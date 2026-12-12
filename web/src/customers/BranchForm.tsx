import type { Problem } from "@distrialdana/api-client";
import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { useForm, useWatch } from "react-hook-form";

import { Button, ProblemAlert } from "../components/ui";
import { panelStyles } from "../panel/PanelLayout";
import { BranchFields } from "./BranchFields";
import { branchInput, branchSchema, emptyBranch, type BranchValues } from "./branchSchema";
import styles from "./Business.module.css";
import { describeBranchChange, useBusinessChanges } from "./businessChanges";
import type { MyRegistration } from "./queries";

type Branch = MyRegistration["branches"][number];

/**
 * Editar una sucursal o agregar otra; las dos van a revisión (HU-CUS-005 CA3).
 *
 * @param current la sucursal que se edita; sin ella, es una nueva
 * @param onClose {@code sent} dice si quedó en revisión
 */
export function BranchForm({ current, municipality = "", onClose }: { current?: Branch; municipality?: string; onClose: (sent: boolean) => void }) {
  const { request } = useBusinessChanges();
  const [problem, setProblem] = useState<Problem | null>(null);
  const {
    register,
    control,
    handleSubmit,
    setFocus,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<BranchValues>({
    resolver: zodResolver(branchSchema),
    defaultValues: current
      ? {
          address: current.address,
          neighborhood: current.neighborhood ?? "",
          municipalityId: current.municipalityId,
          municipalityName: municipality,
          latitude: current.latitude ?? null,
          longitude: current.longitude ?? null,
        }
      : emptyBranch(),
  });

  useEffect(() => setFocus("address"), [setFocus]);

  const onSubmit = handleSubmit(async (values) => {
    setProblem(null);
    const branch = branchInput(values);
    if (current && !describeBranchChange(current, branch, String)) {
      onClose(false);
      return;
    }
    const failed = await request(current ? { changeType: "branch_update", branchId: current.branchId, branch } : { changeType: "new_branch", branch });
    if (failed) {
      setProblem(failed);
      return;
    }
    onClose(true);
  });

  const [address, municipalityName, latitude, longitude] = useWatch({
    control,
    name: ["address", "municipalityName", "latitude", "longitude"],
  });
  const moved = current !== undefined && address.trim() !== current.address;
  const sameLocation = latitude !== null && latitude === current?.latitude && longitude === current.longitude;

  return (
    <form className={styles.branchForm} onSubmit={onSubmit} noValidate aria-label={current ? `Editar ${current.address}` : "Agregar sucursal"}>
      <ProblemAlert problem={problem} />
      <BranchFields
        legend={current ? "Editar sucursal" : "Sucursal nueva"}
        municipalitySearchLabel="Municipio de la sucursal"
        address={register("address")}
        neighborhood={register("neighborhood")}
        errors={errors}
        municipalityName={municipalityName}
        latitude={latitude}
        oldLocation={moved && sameLocation}
        onMunicipality={(id, name) => {
          setValue("municipalityId", id, { shouldValidate: id > 0 });
          setValue("municipalityName", name);
        }}
        onLocation={(newLatitude, newLongitude) => {
          setValue("latitude", newLatitude);
          setValue("longitude", newLongitude);
        }}
      />
      <p className={panelStyles.muted}>
        {current
          ? "Se revisa antes de aplicarse. Mientras tanto, seguimos usando los datos de hoy."
          : "La revisamos y te avisamos cuando puedas pedir desde ella."}
      </p>
      <div className={styles.actions}>
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? "Enviando…" : "Enviar para revisión"}
        </Button>
        <Button variant="ghost" onClick={() => onClose(false)} disabled={isSubmitting}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}
