import { useEffect, useId, useRef, useState } from "react";
import { Link } from "react-router";

import { Button } from "../components/ui";
import styles from "./NotificationBell.module.css";
import { useDismiss, useMarkAllRead, useMarkRead, useNotices, useUnreadCount, type Notice } from "./queries";
import type { RealtimeStatus } from "./useRealtime";

const WHEN = new Intl.DateTimeFormat("es-CO", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", timeZone: "America/Bogota" });

/** HU-NOT-001 CA3: la campana con el número de avisos sin leer, la lista y marcarlos como leídos o borrarlos. */
export function NotificationBell({ realtime }: { realtime: RealtimeStatus }) {
  const [open, setOpen] = useState(false);
  const panelId = useId();
  const wrapper = useRef<HTMLDivElement>(null);
  const unread = useUnreadCount(true);
  const notices = useNotices(open);
  const markRead = useMarkRead();
  const markAll = useMarkAllRead();
  const dismiss = useDismiss();
  const count = unread.data ?? 0;

  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !wrapper.current?.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open]);

  const label = count === 0 ? "Avisos, ninguno sin leer" : `Avisos, ${count} sin leer`;

  return (
    <div className={styles.wrapper} ref={wrapper}>
      <button
        type="button"
        className={styles.bell}
        aria-label={label}
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((v) => !v)}
      >
        <BellIcon />
        {count > 0 && <span className={styles.badge}>{count > 99 ? "99+" : count}</span>}
        <span className={`${styles.dot} ${realtime === "online" ? styles.online : ""}`} aria-hidden="true" />
      </button>
      <span className="visually-hidden" aria-live="polite">
        {count > 0 ? `${count} avisos sin leer` : ""}
      </span>
      {open && (
        <div id={panelId} className={styles.panel} role="region" aria-label="Avisos">
          <div className={styles.panelHeader}>
            <h2>Avisos</h2>
            <Button variant="ghost" disabled={count === 0 || markAll.isPending} onClick={() => markAll.mutate(undefined)}>
              Marcar todos como leídos
            </Button>
          </div>
          {notices.isPending && <p className={styles.empty}>Cargando…</p>}
          {notices.isError && <p className={styles.empty}>No pudimos cargar los avisos.</p>}
          {notices.data?.length === 0 && <p className={styles.empty}>No tienes avisos.</p>}
          <ul className={styles.list}>
            {notices.data?.map((notice) => (
              <NoticeItem
                key={notice.notificationId}
                notice={notice}
                onRead={() => markRead.mutate(notice.notificationId)}
                onDismiss={() => dismiss.mutate(notice.notificationId)}
                onFollow={() => setOpen(false)}
              />
            ))}
          </ul>
          {realtime !== "online" && <p className={styles.offline}>Sin conexión en vivo: los avisos nuevos aparecen al reconectar.</p>}
        </div>
      )}
    </div>
  );
}

function NoticeItem({ notice, onRead, onDismiss, onFollow }: { notice: Notice; onRead: () => void; onDismiss: () => void; onFollow: () => void }) {
  const title = notice.linkPath ? (
    <Link
      to={notice.linkPath}
      onClick={() => {
        if (!notice.read) onRead();
        onFollow();
      }}
    >
      {notice.title}
    </Link>
  ) : (
    notice.title
  );
  return (
    <li className={`${styles.item} ${notice.read ? "" : styles.unread}`}>
      <div className={styles.itemText}>
        <strong>{title}</strong>
        <p>{notice.body}</p>
        <time dateTime={notice.createdAt}>{WHEN.format(new Date(notice.createdAt))}</time>
      </div>
      <div className={styles.itemActions}>
        {!notice.read && (
          <button type="button" className={styles.iconButton} onClick={onRead} aria-label={`Marcar como leído: ${notice.title}`}>
            ✓
          </button>
        )}
        <button type="button" className={styles.iconButton} onClick={onDismiss} aria-label={`Borrar: ${notice.title}`}>
          ×
        </button>
      </div>
    </li>
  );
}

function BellIcon() {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M6 8a6 6 0 1 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
      <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
    </svg>
  );
}
