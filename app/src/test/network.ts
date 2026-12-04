// Un doble de NetInfo que las pruebas pueden prender y apagar. El estado vive en globalThis para que el doble que
// carga jest.mock y el que importa la prueba compartan los mismos oyentes.
type State = { isConnected: boolean; isInternetReachable: boolean };
type Listener = (state: State) => void;

const shared = ((globalThis as { __network?: { online: boolean; listeners: Set<Listener> } }).__network ??= {
  online: true,
  listeners: new Set<Listener>(),
});

const state = (): State => ({ isConnected: shared.online, isInternetReachable: shared.online });

export function setNetwork(online: boolean) {
  shared.online = online;
  shared.listeners.forEach((listener) => listener(state()));
}

export const netInfoMock = {
  __esModule: true,
  default: {
    addEventListener: (listener: Listener) => {
      shared.listeners.add(listener);
      listener(state());
      return () => shared.listeners.delete(listener);
    },
    fetch: async () => state(),
  },
};
