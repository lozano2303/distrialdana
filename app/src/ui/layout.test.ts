import { columnsFor, followBar, tabBarOptionsFor, tabBarPositionFor } from "./layout";

// Más alto para las tarjetas en horizontal (12-ux-ui/design-system.md#otros).

describe("tabBarPositionFor", () => {
  it("en vertical las pestañas van abajo", () => {
    expect(tabBarPositionFor({ width: 800, height: 1280 })).toBe("bottom");
  });

  it("en horizontal pasan a un riel a la izquierda", () => {
    expect(tabBarPositionFor({ width: 1280, height: 800 })).toBe("left");
  });
});

describe("tabBarOptionsFor", () => {
  it("abajo, con ícono y nombre", () => {
    expect(tabBarOptionsFor("bottom")).toMatchObject({ tabBarPosition: "bottom", tabBarShowLabel: true });
  });

  it("el riel va angosto, solo con íconos", () => {
    expect(tabBarOptionsFor("left")).toMatchObject({
      tabBarPosition: "left",
      tabBarVariant: "material",
      tabBarShowLabel: false,
      // Sin nombres al lado del ícono, el riel no toma el ancho de un menú lateral
      tabBarLabelPosition: "below-icon",
    });
  });
});

describe("columnsFor", () => {
  it("celular en vertical: 2", () => {
    expect(columnsFor({ width: 390, height: 844 })).toBe(2);
  });

  it("tablet en vertical: 3", () => {
    expect(columnsFor({ width: 800, height: 1280 })).toBe(3);
  });

  it("en horizontal: 4, para que una tarjeta quepa en el alto", () => {
    expect(columnsFor({ width: 844, height: 390 })).toBe(4);
    expect(columnsFor({ width: 1280, height: 800 })).toBe(4);
  });
});

// Lo mismo que hace la barra en el hilo nativo, para saber en JS si ya se fue del todo.
describe("followBar", () => {
  const start = { offset: 0, lastY: 0 };

  it("se va del todo después de bajar su alto", () => {
    expect(followBar(start, 30, 60).offset).toBe(30);
    expect(followBar(start, 200, 60).offset).toBe(60);
  });

  it("vuelve en cuanto se sube, aunque no se llegue arriba", () => {
    const gone = followBar(start, 800, 60);
    expect(followBar(gone, 770, 60).offset).toBe(30);
  });

  it("el rebote de arriba no la saca de su sitio", () => {
    expect(followBar(start, -40, 60).offset).toBe(0);
  });
});
