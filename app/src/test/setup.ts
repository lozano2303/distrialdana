// Lo que necesitan todas las pruebas: los módulos nativos se cambian por dobles en memoria.
import { configure } from "@testing-library/react-native";
import * as SecureStore from "expo-secure-store";

import { tokens } from "../api/api";
import { setNetwork } from "./network";
import { resetSharedDevice } from "./offlineDevice";

// El primer render de expo-router compila muchas rutas; en WSL sobre /mnt/c tarda varios segundos
configure({ asyncUtilTimeout: 10_000 });
jest.setTimeout(30_000);

// El almacenamiento seguro del dispositivo (Keychain o Keystore), en memoria
jest.mock("expo-secure-store", () => {
  const saved = new Map<string, string>();
  return {
    __saved: saved,
    getItemAsync: jest.fn(async (key: string) => saved.get(key) ?? null),
    setItemAsync: jest.fn(async (key: string, value: string) => void saved.set(key, value)),
    deleteItemAsync: jest.fn(async (key: string) => void saved.delete(key)),
  };
});

// El estado de la red; cada prueba lo cambia con setNetwork (src/test/network.ts)
// eslint-disable-next-line @typescript-eslint/no-require-imports -- jest.mock no deja usar los imports de arriba
jest.mock("@react-native-community/netinfo", () => require("./network").netInfoMock);

// El catálogo descargado: SQLite de Node en una carpeta temporal nueva en cada prueba (src/test/offlineDevice.ts)
// eslint-disable-next-line @typescript-eslint/no-require-imports -- jest.mock no deja usar los imports de arriba
jest.mock("../offline/platform", () => ({ deviceStorage: () => require("./offlineDevice").sharedDevice() }));

// Los íconos son decorativos y lucide-react-native solo publica ESM (.mjs), que Jest no transforma: se dibujan vacíos
jest.mock("lucide-react-native", () => new Proxy({}, { get: (_target, name) => (name === "__esModule" ? true : () => null) }));

// Las fuentes se cargan al instante
jest.mock("expo-font", () => ({ useFonts: () => [true, null], isLoaded: () => true, loadAsync: async () => undefined }));
jest.mock("@expo-google-fonts/blinker", () => ({}));
jest.mock("@expo-google-fonts/inter", () => ({}));

beforeEach(() => {
  (SecureStore as unknown as { __saved: Map<string, string> }).__saved.clear();
  setNetwork(true);
  resetSharedDevice();
});

afterEach(() => {
  // La sesión de la app es una sola por módulo: cada prueba empieza sin ella. Se olvida sin avisarle a la pantalla,
  // que ya se desmontó o se está desmontando
  tokens.reset();
  jest.useRealTimers();
});
