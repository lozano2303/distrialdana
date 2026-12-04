// Más alto para las tarjetas cuando la tablet está en horizontal (12-ux-ui/design-system.md#otros).
import { useState } from "react";
import { Animated, useWindowDimensions } from "react-native";

interface Size {
  width: number;
  height: number;
}

/** En horizontal sobra ancho y falta alto: las pestañas pasan a un riel a la izquierda. */
export function tabBarPositionFor({ width, height }: Size): "bottom" | "left" {
  return width > height ? "left" : "bottom";
}

/**
 * Abajo, ícono y nombre. El riel, solo íconos: con el nombre al lado, la barra toma el ancho de un menú lateral
 * (360 px). El nombre sigue llegando al lector de pantalla.
 */
export function tabBarOptionsFor(position: "bottom" | "left") {
  if (position === "left") {
    return {
      tabBarPosition: "left",
      tabBarVariant: "material",
      tabBarShowLabel: false,
      tabBarLabelPosition: "below-icon",
    } as const;
  }
  return { tabBarPosition: "bottom", tabBarVariant: "uikit", tabBarShowLabel: true, tabBarStyle: { minHeight: 64 } } as const;
}

export function useTabBarOptions() {
  return tabBarOptionsFor(tabBarPositionFor(useWindowDimensions()));
}

/**
 * Columnas del catálogo: 2 en el celular, 3 en la tablet en vertical y 4 en horizontal, donde con menos columnas
 * una tarjeta no cabe en el alto (12-ux-ui/design-system.md#puntos-de-quiebre).
 */
export function columnsFor({ width, height }: Size): number {
  if (width >= 1024 || (width >= 600 && width > height)) return 4;
  if (width >= 600) return 3;
  return 2;
}

/**
 * Una barra que flota sobre una lista: se desliza hacia arriba al bajar y vuelve al subir, sin cambiar el alto de la
 * lista (cambiarlo hace saltar las tarjetas mientras el dedo todavía se mueve). Corre en el hilo nativo.
 */
export function useFloatingBar(height: number) {
  // Si ya se fue del todo (ahí aparece la pestaña) y si la barra lateral está abierta
  const [gone, setGone] = useState(false);
  const [open, setOpen] = useState(false);
  // Se arma una sola vez: los valores animados viven lo que viva la pantalla
  const [bar] = useState(() => {
    const scrollY = new Animated.Value(0);
    // Sin el rebote de arriba (iOS), igual que en followBar
    const y = scrollY.interpolate({ inputRange: [0, 1], outputRange: [0, 1], extrapolateLeft: "clamp" });
    let follow: BarFollow = { offset: 0, lastY: 0 };
    return {
      translateY: Animated.diffClamp(y, 0, height).interpolate({ inputRange: [0, height], outputRange: [0, -height] }),
      onScroll: Animated.event([{ nativeEvent: { contentOffset: { y: scrollY } } }], {
        useNativeDriver: true,
        // En JS solo se decide si mostrar la pestaña: cambia pocas veces, no en cada cuadro
        listener: (event: { nativeEvent: { contentOffset: { y: number } } }) => {
          follow = followBar(follow, event.nativeEvent.contentOffset.y, height);
          const isGone = follow.offset >= height;
          setGone(isGone);
          // Al volver la fila, la barra lateral sobra
          if (!isGone) setOpen(false);
        },
      }),
    };
  });
  return { ...bar, gone, open, setOpen };
}

export interface BarFollow {
  /** Cuánto se ha ido la barra, de 0 a su alto. */
  offset: number;
  lastY: number;
}

/** Lo que hace `Animated.diffClamp` en el hilo nativo, para saber en JS si la barra ya se fue del todo. */
export function followBar({ offset, lastY }: BarFollow, rawY: number, height: number): BarFollow {
  const y = Math.max(rawY, 0);
  return { offset: Math.min(Math.max(offset + y - lastY, 0), height), lastY: y };
}
