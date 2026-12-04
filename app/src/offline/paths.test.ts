import { filePath, fileUri } from "./paths";

// expo-file-system falla con "URI is not absolute" si recibe una ruta sin file:// (pasó en Android con Expo Go).

it("a una ruta le pone file://", () => {
  expect(fileUri("/data/user/0/host.exp.exponent/files/SQLite")).toBe("file:///data/user/0/host.exp.exponent/files/SQLite");
});

it("una URL queda igual", () => {
  expect(fileUri("file:///var/mobile/Documents/SQLite")).toBe("file:///var/mobile/Documents/SQLite");
});

it("expo-sqlite recibe la carpeta como ruta, sin file:// y sin escapar", () => {
  expect(filePath("file:///data/user/0/host.exp.exponent/files/Experience%20Data/catalog-db/")).toBe(
    "/data/user/0/host.exp.exponent/files/Experience Data/catalog-db/",
  );
  expect(filePath("/data/catalog-db")).toBe("/data/catalog-db");
});
