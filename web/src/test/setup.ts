import "@testing-library/jest-dom/vitest";

import { cleanup } from "@testing-library/react";
import { afterEach, beforeEach, vi } from "vitest";

// Sin globals de Vitest, Testing Library no limpia solo entre pruebas
afterEach(() => cleanup());

// jsdom no abre los <dialog>
HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
  this.open = true;
};
HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
  this.open = false;
};

// Las pruebas no dependen del .env local: sin client ID no aparece el botón de Google (las suyas lo ponen)
beforeEach(() => {
  vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "");
  vi.stubEnv("VITE_WHATSAPP_NUMBER", "");
});
afterEach(() => vi.unstubAllEnvs());
