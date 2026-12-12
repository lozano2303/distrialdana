import type { CustomersSchemas, Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef } from "react";

import { api, problemOf } from "../api/api";
import { customerKeys } from "./queries";

export type MyChange = CustomersSchemas["MyBusinessChange"];
type Branch = CustomersSchemas["BranchInput"];
type MainInfo = CustomersSchemas["MainInfoInput"];

/**
 * Pedir y cancelar cambios del negocio aprobado (HU-CUS-005). Después de cada uno se vuelve a leer el negocio: lo que
 * está en revisión lo dice la API, no esta pantalla.
 */
export function useBusinessChanges() {
  const queryClient = useQueryClient();
  const reload = () => queryClient.invalidateQueries({ queryKey: customerKeys.mine });

  /** Devuelve el problema, o null si quedó en revisión. */
  const request = async (body: CustomersSchemas["BusinessChangeInput"]): Promise<Problem | null> => {
    const { error, response } = await api.customers.POST("/me/business-registration/changes", { body });
    // 409: alguien lo movió desde otra parte; lo que se ve ya no es lo que hay
    if (response.ok || response.status === 409) await reload();
    return response.ok ? null : problemOf(error);
  };

  /** {@code closed}: el cambio ya no está en revisión, porque se canceló o porque ya lo habían revisado. */
  const cancel = async (changeId: string): Promise<{ closed: boolean; message: string }> => {
    const { error, response } = await api.customers.POST("/me/business-registration/changes/{changeId}/cancel", {
      params: { path: { changeId } },
    });
    if (response.ok) {
      await reload();
      return { closed: true, message: "Cancelaste el cambio." };
    }
    if (response.status === 409) {
      await reload();
      return { closed: true, message: "Ya habíamos revisado ese cambio. Estos son tus datos de ahora." };
    }
    const problem = problemOf(error);
    return { closed: false, message: problem.detail ?? problem.title };
  };

  return { request, cancel };
}

/** Lo que pide frente a lo de hoy: "dirección Calle 4 # 5-6, sin ubicación". */
export function describeBranchChange(today: Branch, requested: Branch, municipality: (id: number) => string): string {
  const parts: string[] = [];
  if (today.address !== requested.address) parts.push(`dirección ${requested.address}`);
  if ((today.neighborhood ?? null) !== (requested.neighborhood ?? null)) {
    parts.push(requested.neighborhood ? `barrio ${requested.neighborhood}` : "sin barrio");
  }
  if (today.municipalityId !== requested.municipalityId) parts.push(`municipio ${municipality(requested.municipalityId)}`);
  if (today.latitude !== requested.latitude || today.longitude !== requested.longitude) {
    parts.push(requested.latitude == null ? "sin ubicación" : "ubicación nueva");
  }
  return parts.join(", ");
}

export function describeMainInfoChange(today: Partial<MainInfo>, requested: MainInfo): string {
  const parts: string[] = [];
  if (today.legalName !== requested.legalName) parts.push(`razón social ${requested.legalName}`);
  if (today.businessName !== requested.businessName) parts.push(`nombre ${requested.businessName}`);
  return parts.join(", ");
}

/**
 * Al cerrar un formulario o cancelar, el botón que se usó desaparece. Esto lleva el foco al elemento marcado con
 * {@code data-return-focus}: el botón de editar ("button") o el recuadro de lo que quedó en revisión ("notice"). Los
 * datos nuevos se pintan un momento después, así que espera a que ese elemento esté.
 */
export function useReturnFocus<T extends HTMLElement>() {
  const container = useRef<T>(null);
  const returning = useRef<"button" | "notice" | null>(null);
  useEffect(() => {
    if (!returning.current) return;
    const target = container.current?.querySelector<HTMLElement>(`[data-return-focus="${returning.current}"]`);
    if (target) {
      returning.current = null;
      target.focus();
    }
  });
  return { container, returnFocus: (to: "button" | "notice") => void (returning.current = to) };
}
