import { useId, useLayoutEffect, useRef, type ReactNode } from "react";

import styles from "./Dialog.module.css";

/**
 * Una ventana sobre la página, con el <dialog> del navegador: el foco queda adentro, Escape la cierra y, al cerrarla,
 * el foco vuelve a donde estaba. Existe mientras esté montada.
 */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useLayoutEffect(() => {
    const element = dialog.current;
    element?.showModal();
    // Antes de que React la quite de la página: así el navegador devuelve el foco
    return () => element?.close();
  }, []);
  return (
    <dialog
      ref={dialog}
      className={styles.dialog}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      // El fondo es el mismo <dialog>; lo de adentro es otro elemento
      onClick={(event) => event.target === event.currentTarget && onClose()}
    >
      <div className={styles.body}>
        <h2 id={titleId}>{title}</h2>
        {children}
      </div>
    </dialog>
  );
}

export const dialogActions = styles.actions;
