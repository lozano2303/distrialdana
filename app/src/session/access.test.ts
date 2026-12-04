import { canUseFieldApp, seesRoute } from "./access";

describe("acceso a la app de campo", () => {
  it.each([
    [["sales_advisor"], true],
    [["merchandiser"], true],
    [["customer", "merchandiser"], true],
    [["customer"], false],
    [["admin"], false],
    [[], false],
  ])("con los roles %j entra: %s", (roles, expected) => {
    expect(canUseFieldApp(roles)).toBe(expected);
  });

  it("Mi ruta es solo del mercaderista", () => {
    expect(seesRoute(["merchandiser"])).toBe(true);
    expect(seesRoute(["sales_advisor"])).toBe(false);
  });
});
