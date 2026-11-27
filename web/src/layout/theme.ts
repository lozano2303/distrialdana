// El tema de la web: el del sistema, o claro u oscuro si la persona lo eligió. Se guarda en este navegador
// (es una preferencia de quien mira, no un dato de la cuenta).
export type ThemeChoice = "system" | "light" | "dark";

const KEY = "theme";

export function readTheme(): ThemeChoice {
  try {
    const value = localStorage.getItem(KEY);
    return value === "light" || value === "dark" ? value : "system";
  } catch {
    return "system";
  }
}

export function applyTheme(choice: ThemeChoice): void {
  const root = document.documentElement;
  if (choice === "system") delete root.dataset.theme;
  else root.dataset.theme = choice;
  try {
    if (choice === "system") localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, choice);
  } catch {
    // Sin almacenamiento (modo privado): el tema dura mientras la página esté abierta
  }
}

export const NEXT: Record<ThemeChoice, ThemeChoice> = { system: "light", light: "dark", dark: "system" };
export const LABEL: Record<ThemeChoice, string> = { system: "Tema del sistema", light: "Tema claro", dark: "Tema oscuro" };
