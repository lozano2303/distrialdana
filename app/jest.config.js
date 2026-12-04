// Pruebas de la app con jest-expo y Testing Library de React Native (TD-023, 11-quality/testing-strategy.md).
module.exports = {
  preset: "jest-expo",
  setupFilesAfterEnv: ["<rootDir>/src/test/setup.ts"],
  // Con pnpm, los paquetes viven en node_modules/.pnpm/<paquete>/node_modules/<paquete>: la carpeta .pnpm no se
  // ignora y se decide por el paquete de adentro. Los de React Native y Expo se publican sin compilar.
  transformIgnorePatterns: [
    "node_modules/(?!(\.pnpm|(jest-)?react-native|@react-native(-community)?|expo(nent)?|@expo(nent)?/.*|@expo-google-fonts/.*|react-navigation|@react-navigation/.*|@distrialdana/.*|openapi-fetch|standard-navigation))",
  ],
  // renderRouter de expo-router prende relojes falsos. Las respuestas del servidor falso (Response.json) se leen con
  // nextTick y setImmediate, que tienen que seguir siendo reales para que las esperas vean llegar los datos.
  fakeTimers: { doNotFake: ["nextTick", "setImmediate", "queueMicrotask"] },
};
