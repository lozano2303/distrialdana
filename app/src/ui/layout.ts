// Más alto para las tarjetas cuando la tablet está en horizontal (12-ux-ui/design-system.md#otros).
import { useRef, useState } from "react";
import { LayoutAnimation, type NativeScrollEvent, type NativeSyntheticEvent, useWindowDimensions } from "react-native";

/** En horizontal sobra ancho y falta alto: las pestañas pasan a un riel a la izquierda. */
export function tabBarPositionFor({ width, height }: { width: number; height: number }): "bottom" | "left" {
  return width > height ? "left" : "bottom";
}

export function useTabBarPosition() {
  return tabBarPositionFor(useWindowDimensions());
}

/** Cuánto hay que desplazarse, hacia abajo o hacia arriba, para esconder o mostrar. Evita que tiemble con el dedo. */
const STEP = 48;
/** Con menos lista que esto no se esconde: al ganar el alto la lista dejaría de desplazarse y volvería a aparecer. */
const MIN_ROOM = 160;

export interface ScrollFollow {
  visible: boolean;
  /** Dónde se dio la vuelta por última vez: el punto más bajo visible o el más alto escondido. */
  anchor: number;
}

export function followScroll(state: ScrollFollow, { y, room }: { y: number; room: number }): ScrollFollow {
  if (y <= 0 || room < MIN_ROOM) return { visible: true, anchor: Math.max(y, 0) };
  if (state.visible) {
    if (y - state.anchor > STEP) return { visible: false, anchor: y };
    return y < state.anchor ? { visible: true, anchor: y } : state;
  }
  if (state.anchor - y > STEP) return { visible: true, anchor: y };
  return y > state.anchor ? { visible: false, anchor: y } : state;
}

/** Lo que está sobre una lista (los segmentos) se esconde al bajar y vuelve al subir. */
export function useHideOnScroll() {
  const state = useRef<ScrollFollow>({ visible: true, anchor: 0 });
  const [visible, setVisible] = useState(true);

  const onScroll = ({ nativeEvent }: NativeSyntheticEvent<NativeScrollEvent>) => {
    const next = followScroll(state.current, {
      y: nativeEvent.contentOffset.y,
      room: nativeEvent.contentSize.height - nativeEvent.layoutMeasurement.height,
    });
    if (next.visible !== state.current.visible) {
      LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut);
      setVisible(next.visible);
    }
    state.current = next;
  };

  return { visible, onScroll };
}
