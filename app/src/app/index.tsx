import { Redirect } from "expo-router";

/** Al abrir, el catálogo: es para lo que se usa la app. */
export default function Index() {
  return <Redirect href="/catalog" />;
}
