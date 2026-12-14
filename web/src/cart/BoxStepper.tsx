import type { ReactNode } from "react";

import styles from "./Cart.module.css";

/** Lo escrito como número entero de cajas, o null si no sirve. */
export function parseBoxes(text: string): number | null {
  const boxes = Number(text);
  return text.trim() !== "" && Number.isInteger(boxes) && boxes > 0 ? boxes : null;
}

/**
 * [ − ] 2 [ + ], y el número también se puede escribir. Los botones y el campo dicen de qué producto son. {@code onStep}
 * es con los botones y {@code onType} al escribir: el carrito espera a que la persona termine de escribir.
 */
export function BoxStepper({
  name,
  text,
  max,
  onStep,
  onType,
  onDone,
  children,
}: {
  name: string;
  text: string;
  max?: number;
  onStep: (boxes: number) => void;
  onType: (text: string) => void;
  /** Terminó de escribir: Enter o salir del campo. */
  onDone?: () => void;
  children?: ReactNode;
}) {
  const boxes = parseBoxes(text) ?? 0;
  return (
    <div className={styles.stepper}>
      <button type="button" className={styles.step} aria-label={`Restar una caja de ${name}`} disabled={boxes <= 1} onClick={() => onStep(boxes - 1)}>
        −
      </button>
      <input
        type="number"
        inputMode="numeric"
        min={1}
        step={1}
        aria-label={`Cajas de ${name}`}
        className={styles.stepValue}
        value={text}
        onChange={(event) => onType(event.target.value)}
        onBlur={onDone}
        onKeyDown={(event) => {
          if (event.key === "Enter" && onDone) onDone();
        }}
      />
      <button type="button" className={styles.step} aria-label={`Sumar una caja de ${name}`} disabled={max !== undefined && boxes >= max} onClick={() => onStep(boxes + 1)}>
        +
      </button>
      {children}
    </div>
  );
}
