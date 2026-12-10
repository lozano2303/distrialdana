import { afterEach, describe, expect, it, vi } from "vitest";

import { applyTheme, readTheme, shownTheme, toggledTheme } from "./theme";

const systemIs = (dark: boolean) =>
  vi.stubGlobal("matchMedia", (query: string) => ({ matches: dark && query.includes("dark"), media: query }));

describe("tema", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    applyTheme("system");
  });

  it("la primera vez sigue al sistema y el botón pasa al contrario", () => {
    systemIs(true);
    expect(readTheme()).toBe("system");
    expect(shownTheme("system")).toBe("dark");
    expect(toggledTheme("system")).toBe("light");
  });

  it("después solo cambia entre claro y oscuro, sin volver al del sistema", () => {
    systemIs(false);
    expect(toggledTheme("light")).toBe("dark");
    expect(toggledTheme("dark")).toBe("light");
    applyTheme("dark");
    expect(readTheme()).toBe("dark");
    expect(document.documentElement.dataset.theme).toBe("dark");
  });
});
