import type { NotificationsSchemas } from "@distrialdana/api-client";
import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type Notice = NotificationsSchemas["Notification"];

export const keys = {
  all: ["notifications"] as const,
  unread: ["notifications", "unread"] as const,
  list: ["notifications", "list"] as const,
};

/** Cuántos avisos aparecen al abrir la campana; el resto, en la página de avisos (más adelante). */
const PAGE = 10;

export function useUnreadCount(enabled: boolean) {
  return useQuery({
    queryKey: keys.unread,
    enabled,
    queryFn: async () => {
      const { data, error } = await api.notifications.GET("/me/notifications/unread-count");
      if (!data) throw problemOf(error);
      return data.unread;
    },
  });
}

export function useNotices(enabled: boolean) {
  return useQuery({
    queryKey: keys.list,
    enabled,
    queryFn: async () => {
      const { data, error } = await api.notifications.GET("/me/notifications", { params: { query: { limit: PAGE } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}

/** Lo que llega por /user/queue/notifications: el aviso nuevo va arriba y el número se reemplaza. */
export function receive(queryClient: QueryClient, notice: Notice, unread: number) {
  queryClient.setQueryData<number>(keys.unread, unread);
  queryClient.setQueryData<Notice[]>(keys.list, (current) =>
    current ? [notice, ...current.filter((n) => n.notificationId !== notice.notificationId)].slice(0, PAGE) : current,
  );
}

function useNoticeMutation(action: (id?: string) => Promise<unknown>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: action,
    onSettled: () => queryClient.invalidateQueries({ queryKey: keys.all }),
  });
}

export function useMarkRead() {
  return useNoticeMutation(async (id) => {
    const { error } = await api.notifications.POST("/me/notifications/{notificationId}/read", {
      params: { path: { notificationId: id! } },
    });
    if (error) throw problemOf(error);
  });
}

export function useMarkAllRead() {
  return useNoticeMutation(async () => {
    const { error } = await api.notifications.POST("/me/notifications/read-all");
    if (error) throw problemOf(error);
  });
}

export function useDismiss() {
  return useNoticeMutation(async (id) => {
    const { error } = await api.notifications.DELETE("/me/notifications/{notificationId}", {
      params: { path: { notificationId: id! } },
    });
    if (error) throw problemOf(error);
  });
}
