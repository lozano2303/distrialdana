import type { Problem } from "@distrialdana/api-client";
import { useEffect, useRef, useState, type FormEvent } from "react";

import { problemOf } from "../api/api";
import { Alert, Button, checkClass, ProblemAlert } from "../components/ui";
import { AcceptanceText, useLegalDocuments } from "../pages/legal";
import styles from "./GoogleSignIn.module.css";
import { googleClientId, loadGoogle } from "./google";
import { useSession } from "./SessionProvider";

/** El tema del botón de Google según el de la web: Google solo ofrece claro (outline) u oscuro (filled_black). */
function googleTheme(): "outline" | "filled_black" {
  const chosen = document.documentElement.dataset.theme;
  const dark = chosen ? chosen === "dark" : window.matchMedia?.("(prefers-color-scheme: dark)").matches;
  return dark ? "filled_black" : "outline";
}

/**
 * HU-SEC-002 CA3: entrar o crear la cuenta con Google. Con el botón oficial, Google le entrega a la web el token de
 * identidad y la API lo valida. Si el correo no tiene cuenta, la API responde policy_acceptance_required sin guardar
 * nada: se muestran los documentos y se reenvía el mismo token con los que aceptó. Al entrar, la sesión cambia y la
 * pantalla de ingreso lleva sola a donde iba la persona. Sin VITE_GOOGLE_CLIENT_ID no aparece.
 */
export function GoogleSignIn({ context }: { context: "signin" | "signup" }) {
  const clientId = googleClientId();
  if (!clientId) return null;
  return <GoogleButton clientId={clientId} context={context} />;
}

function GoogleButton({ clientId, context }: { clientId: string; context: "signin" | "signup" }) {
  const { loginWithGoogle } = useSession();
  const slot = useRef<HTMLDivElement>(null);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [unavailable, setUnavailable] = useState(false);
  const [pendingToken, setPendingToken] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    // Lo que hace la web con el token que entrega Google (loginWithGoogle y los setters no cambian entre renders)
    const onCredential = (token: string) => {
      setProblem(null);
      loginWithGoogle(token).catch((error: unknown) => {
        const failure = problemOf(error);
        if (failure.code === "policy_acceptance_required") setPendingToken(token);
        else setProblem(failure);
      });
    };
    loadGoogle()
      .then((google) => {
        if (!active || !slot.current) return;
        google.initialize({ client_id: clientId, context, callback: (response) => onCredential(response.credential) });
        google.renderButton(slot.current, {
          type: "standard",
          theme: googleTheme(),
          size: "large",
          text: "continue_with",
          shape: "rectangular",
          logo_alignment: "left",
          width: Math.min(400, Math.max(200, slot.current.offsetWidth)),
          locale: "es",
        });
      })
      .catch(() => {
        if (active) setUnavailable(true);
      });
    return () => {
      active = false;
    };
  }, [clientId, context, loginWithGoogle]);

  return (
    <div className={styles.google}>
      <p className={styles.divider}>
        <span>o</span>
      </p>
      <ProblemAlert problem={problem} />
      {pendingToken ? (
        <NewAccountWithGoogle
          token={pendingToken}
          onCancel={() => setPendingToken(null)}
          onProblem={(failure) => {
            setPendingToken(null);
            setProblem(failure);
          }}
        />
      ) : unavailable ? (
        <p className={styles.muted}>No pudimos cargar el botón de Google. Revisa tu conexión o entra con tu correo.</p>
      ) : null}
      {/* El botón lo pinta Google aquí; se esconde mientras se aceptan los documentos */}
      <div ref={slot} className={styles.slot} hidden={Boolean(pendingToken)} />
    </div>
  );
}

/** La primera vez con Google: aceptar los documentos para crear la cuenta, sin escribir nada más. */
function NewAccountWithGoogle({
  token,
  onCancel,
  onProblem,
}: {
  token: string;
  onCancel: () => void;
  onProblem: (problem: Problem) => void;
}) {
  const { loginWithGoogle } = useSession();
  const documents = useLegalDocuments();
  const [accepted, setAccepted] = useState(false);
  const [missing, setMissing] = useState(false);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!accepted) {
      setMissing(true);
      return;
    }
    setBusy(true);
    try {
      await loginWithGoogle(
        token,
        (documents.data ?? []).map((document) => document.legalDocumentId),
      );
    } catch (error) {
      setBusy(false);
      onProblem(problemOf(error));
    }
  };

  return (
    <form onSubmit={submit} noValidate>
      <Alert tone="info" title="Es la primera vez que entras con Google">
        Para crear tu cuenta con ese correo, acepta los documentos. Usaremos el nombre que tienes en Google.
      </Alert>
      {documents.isError && <ProblemAlert problem={problemOf(documents.error)} />}
      <label className={checkClass}>
        <input
          type="checkbox"
          checked={accepted}
          onChange={(event) => {
            setAccepted(event.target.checked);
            setMissing(false);
          }}
          aria-invalid={missing ? true : undefined}
        />
        <AcceptanceText documents={documents.data} pending={documents.isPending} />
      </label>
      {missing && (
        <p role="alert" className={styles.error}>
          Acepta la política de datos y los términos para continuar.
        </p>
      )}
      <Button type="submit" full disabled={busy || !documents.data}>
        {busy ? "Creando…" : "Crear mi cuenta con Google"}
      </Button>
      <p className={styles.center}>
        <Button variant="ghost" onClick={onCancel}>
          Cancelar
        </Button>
      </p>
    </form>
  );
}
