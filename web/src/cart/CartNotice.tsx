import { useEffect } from "react";
import { Link } from "react-router";

import styles from "./Cart.module.css";

export interface Notice {
  tone: "ok" | "error";
  text: string;
  /** La página donde pasó. */
  path: string;
  /** Con el enlace "Ver carrito". */
  toCart?: boolean;
}

const VISIBLE = 6_000;

/**
 * La notificación breve de abajo (12-ux-ui/design-system.md). Lo que salió bien se cierra solo; un error queda hasta
 * que la persona lo cierre o intente otra vez.
 */
export function CartNotice({ notice, onClose }: { notice: Notice | null; onClose: () => void }) {
  useEffect(() => {
    if (notice?.tone !== "ok") return;
    const timer = setTimeout(onClose, VISIBLE);
    return () => clearTimeout(timer);
    // onClose cambia en cada pintada; el tiempo solo se reinicia con otro aviso
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [notice]);

  return (
    <div className={styles.noticeArea}>
      {/* Siempre está en la página: así el lector de pantalla anuncia el mensaje cuando llega */}
      <div aria-live="polite">
        {notice?.tone === "ok" && (
          <p className={styles.notice}>
            <span>{notice.text}</span>
            {notice.toCart && (
              <Link to="/carrito" onClick={onClose}>
                Ver carrito
              </Link>
            )}
          </p>
        )}
      </div>
      {notice?.tone === "error" && (
        <div role="alert" className={`${styles.notice} ${styles.noticeError}`}>
          <span>{notice.text}</span>
          <button type="button" onClick={onClose} className={styles.noticeClose}>
            Cerrar
          </button>
        </div>
      )}
    </div>
  );
}
