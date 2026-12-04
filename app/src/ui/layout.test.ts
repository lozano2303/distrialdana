import { followScroll, tabBarPositionFor } from "./layout";

// Más alto para las tarjetas en horizontal (12-ux-ui/design-system.md#otros).

describe("tabBarPositionFor", () => {
  it("en vertical las pestañas van abajo", () => {
    expect(tabBarPositionFor({ width: 800, height: 1280 })).toBe("bottom");
  });

  it("en horizontal pasan a un riel a la izquierda", () => {
    expect(tabBarPositionFor({ width: 1280, height: 800 })).toBe("left");
  });
});

describe("followScroll", () => {
  const shown = { visible: true, anchor: 0 };
  const long = 1400;

  it("se esconde al bajar un buen tramo", () => {
    expect(followScroll(shown, { y: 60, room: long }).visible).toBe(false);
  });

  it("no se esconde por un temblor del dedo", () => {
    expect(followScroll(shown, { y: 10, room: long }).visible).toBe(true);
  });

  it("vuelve al subir un buen tramo, aunque no llegue arriba", () => {
    const hidden = followScroll(shown, { y: 600, room: long });
    expect(followScroll(hidden, { y: 540, room: long }).visible).toBe(true);
  });

  it("escondido, seguir bajando no lo trae de vuelta", () => {
    let state = followScroll(shown, { y: 300, room: long });
    state = followScroll(state, { y: 700, room: long });
    expect(followScroll(state, { y: 690, room: long }).visible).toBe(false);
  });

  it("arriba del todo siempre se ve", () => {
    const hidden = followScroll(shown, { y: 300, room: long });
    expect(followScroll(hidden, { y: 0, room: long }).visible).toBe(true);
  });

  it("con poca lista no se esconde, para que no salte al ganar el alto", () => {
    expect(followScroll(shown, { y: 80, room: 80 }).visible).toBe(true);
  });
});
