import { describe, expect, it, vi } from "vitest";

import { LiveTopics } from "./liveTopics";

function connection() {
  const open = new Map<string, (frame: { body: string }) => void>();
  const unsubscribed: string[] = [];
  return {
    open,
    unsubscribed,
    subscribe: vi.fn((destination: string, onFrame: (frame: { body: string }) => void) => {
      open.set(destination, onFrame);
      return { unsubscribe: () => void (unsubscribed.push(destination), open.delete(destination)) };
    }),
  };
}

const frame = (data: object) => ({ body: JSON.stringify({ type: "algo", occurredAt: "2026-12-14T15:00:00Z", data }) });

describe("LiveTopics", () => {
  it("se suscribe al conectarse y, si ya estaba conectada, al momento", () => {
    const live = new LiveTopics();
    const got: unknown[] = [];
    live.listen("/topic/a", (data) => got.push(data));
    const c = connection();
    live.connected(c);
    live.listen("/topic/b", (data) => got.push(data));
    c.open.get("/topic/a")!(frame({ n: 1 }));
    c.open.get("/topic/b")!(frame({ n: 2 }));
    expect(got).toEqual([{ n: 1 }, { n: 2 }]);
  });

  it("dos que escuchan lo mismo comparten la suscripción, y se suelta cuando sale el último", () => {
    const live = new LiveTopics();
    const c = connection();
    live.connected(c);
    const one = vi.fn();
    const two = vi.fn();
    const stopOne = live.listen("/topic/a", one);
    const stopTwo = live.listen("/topic/a", two);
    expect(c.subscribe).toHaveBeenCalledTimes(1);
    stopOne();
    expect(c.unsubscribed).toEqual([]);
    c.open.get("/topic/a")!(frame({ n: 1 }));
    expect(one).not.toHaveBeenCalled();
    expect(two).toHaveBeenCalledWith({ n: 1 }, "algo");
    stopTwo();
    stopTwo();
    expect(c.unsubscribed).toEqual(["/topic/a"]);
  });

  it("al reconectarse vuelve a suscribirse y avisa, porque pudo perderse algo; la primera vez no", () => {
    const live = new LiveTopics();
    const again = vi.fn();
    live.listen("/topic/a", () => undefined, again);
    live.connected(connection());
    expect(again).not.toHaveBeenCalled();
    live.disconnected();
    const second = connection();
    live.connected(second);
    expect([...second.open.keys()]).toEqual(["/topic/a"]);
    expect(again).toHaveBeenCalledTimes(1);
  });

  it("si la conexión se cayó, dejar de escuchar no la usa", () => {
    const live = new LiveTopics();
    const c = connection();
    const stop = live.listen("/topic/a", () => undefined);
    live.connected(c);
    live.disconnected();
    stop();
    expect(c.unsubscribed).toEqual([]);
    const second = connection();
    live.connected(second);
    expect(second.subscribe).not.toHaveBeenCalled();
  });

  it("con otra sesión, la primera conexión no cuenta como reconexión", () => {
    const live = new LiveTopics();
    const again = vi.fn();
    live.listen("/topic/a", () => undefined, again);
    live.connected(connection());
    live.reset();
    live.connected(connection());
    expect(again).not.toHaveBeenCalled();
  });
});
