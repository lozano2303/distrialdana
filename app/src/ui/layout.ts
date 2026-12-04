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
 * Lo que aparece cuando una lista ya pasó cierto punto (la pestaña de los segmentos, cuando la fila de arriba se fue).
 * `reveal` va de 0 a 1 en el hilo nativo, siguiendo el dedo; `past` es lo mismo en JS, para poder tocarla, y solo
 * cambia al cruzar el punto. Subir un poco no la esconde: depende de dónde está la lista, no de hacia dónde va.
 */
export function useRevealPast(threshold: number) {
  const [past, setPast] = useState(false);
  const [open, setOpen] = useState(false);
  // Se arma una sola vez: los valores animados viven lo que viva la pantalla
  const [scroll] = useState(() => {
    const scrollY = new Animated.Value(0);
    return {
      reveal: scrollY.interpolate({ inputRange: [threshold, threshold + 32], outputRange: [0, 1], extrapolate: "clamp" }),
      onScroll: Animated.event([{ nativeEvent: { contentOffset: { y: scrollY } } }], {
        useNativeDriver: true,
        listener: (event: { nativeEvent: { contentOffset: { y: number } } }) => {
          const isPast = event.nativeEvent.contentOffset.y > threshold;
          setPast(isPast);
          // De vuelta arriba, la fila está a la vista y la barra lateral sobra
          if (!isPast) setOpen(false);
        },
      }),
    };
  });
  return { ...scroll, past, open, setOpen };
}
