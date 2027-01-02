import type { SecuritySchemas } from "@distrialdana/api-client";
import { useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";
import { editedWithVersion } from "../api/versioned";

export type Session = SecuritySchemas["Session"];

export const accountKeys = {
  me: ["account", "me"] as const,
  sessions: ["account", "sessions"] as const,
};

/** Mi cuenta con su versión (ETag): hace falta para cambiar los datos con If-Match. */
export function useMyAccount() {
  return useQuery({
    queryKey: accountKeys.me,
    queryFn: async () => {
      const { data, error, response } = await api.security.GET("/me");
      if (!data) throw problemOf(error);
      return { me: data, etag: response.headers.get("ETag") ?? "" };
    },
    ...editedWithVersion,
  });
}

export function useMySessions() {
  return useQuery({
    queryKey: accountKeys.sessions,
    queryFn: async () => {
      const { data, error } = await api.security.GET("/me/sessions");
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}

const dateFormat = new Intl.DateTimeFormat("es-CO", { dateStyle: "medium", timeStyle: "short" });

const dayFormat = new Intl.DateTimeFormat("es-CO", { dateStyle: "medium" });

/** Solo el día, sin la hora. */
export function formatDay(value: string): string {
  return dayFormat.format(new Date(value));
}

export function formatDate(value: string): string {
  return dateFormat.format(new Date(value));
}
