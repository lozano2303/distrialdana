import type { SecuritySchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQueries, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";
import { editedWithVersion } from "../../api/versioned";

export type UserSummary = SecuritySchemas["UserSummary"];
export type Role = SecuritySchemas["Role"];

export interface UserFilters {
  q?: string;
  status?: UserSummary["status"];
  role?: string;
  sort?: string;
  page: number;
}

export const adminKeys = {
  users: (filters: UserFilters) => ["admin", "users", filters] as const,
  user: (userId: string) => ["admin", "user", userId] as const,
  roles: ["admin", "roles"] as const,
};

export const PAGE_SIZE = 20;

export function useUsers(filters: UserFilters, enabled = true) {
  return useQuery({
    queryKey: adminKeys.users(filters),
    enabled,
    queryFn: async () => {
      const { data, error } = await api.security.GET("/users", {
        params: {
          query: {
            q: filters.q || undefined,
            status: filters.status,
            role: filters.role || undefined,
            sort: filters.sort || undefined,
            page: filters.page,
            size: PAGE_SIZE,
          },
        },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    // Al cambiar de página o de filtro, la tabla anterior queda mientras llega la nueva
    placeholderData: keepPreviousData,
  });
}

/** Un usuario con su versión (ETag), que piden los cambios de estado y de roles. */
export function useUser(userId: string) {
  return useQuery({
    queryKey: adminKeys.user(userId),
    queryFn: async () => {
      const { data, error, response } = await api.security.GET("/users/{userId}", { params: { path: { userId } } });
      if (!data) throw problemOf(error);
      return { user: data, etag: response.headers.get("ETag") ?? "" };
    },
    ...editedWithVersion,
  });
}

/** Varios usuarios a la vez, para poner nombre a quien aparece en la auditoría. Cada uno se pide una sola vez. */
export function useUsersById(userIds: string[]) {
  return useQueries({
    queries: userIds.map((userId) => ({
      queryKey: adminKeys.user(userId),
      queryFn: async () => {
        const { data, error, response } = await api.security.GET("/users/{userId}", { params: { path: { userId } } });
        if (!data) throw problemOf(error);
        return { user: data, etag: response.headers.get("ETag") ?? "" };
      },
      staleTime: 5 * 60_000,
    })),
  });
}

export function useRoles() {
  return useQuery({
    queryKey: adminKeys.roles,
    queryFn: async () => {
      const { data, error } = await api.security.GET("/roles");
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: 10 * 60_000,
  });
}

export function displayName(user: Pick<UserSummary, "firstName" | "lastName" | "email">): string {
  const name = [user.firstName, user.lastName].filter(Boolean).join(" ");
  return name || user.email;
}
