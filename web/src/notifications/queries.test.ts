import { QueryClient } from "@tanstack/react-query";
import { describe, expect, it } from "vitest";

import { keys, receive, type Notice } from "./queries";

const notice = (id: string, read = false): Notice => ({
  notificationId: id,
  type: "password_changed",
  title: `Aviso ${id}`,
  body: "Cuerpo",
  linkPath: null,
  read,
  createdAt: "2026-11-27T15:00:00Z",
});

describe("receive", () => {
  it("pone el aviso nuevo arriba y reemplaza el número de la campana", () => {
    const client = new QueryClient();
    client.setQueryData(keys.unread, 1);
    client.setQueryData(keys.list, [notice("a")]);

    receive(client, notice("b"), 2);

    expect(client.getQueryData(keys.unread)).toBe(2);
    expect(client.getQueryData<Notice[]>(keys.list)?.map((n) => n.notificationId)).toEqual(["b", "a"]);
  });

  it("no lo repite si ya estaba, y no arma la lista si nunca se abrió", () => {
    const client = new QueryClient();
    client.setQueryData(keys.list, [notice("a")]);
    receive(client, notice("a"), 1);
    expect(client.getQueryData<Notice[]>(keys.list)).toHaveLength(1);

    const fresh = new QueryClient();
    receive(fresh, notice("x"), 5);
    expect(fresh.getQueryData(keys.list)).toBeUndefined();
    expect(fresh.getQueryData(keys.unread)).toBe(5);
  });
});
