import { describe, expect, it } from "vitest";
import {
  districtsForCity,
  normalizeLocationName,
  parseCityLocations,
} from "./locations.js";

describe("Vietnam locality suggestions", () => {
  const cities = parseCityLocations([
    {
      name: "Thành phố Hà Nội",
      districts: [{ name: "Quận Ba Đình" }, { name: "Huyện Sóc Sơn" }],
    },
  ]);

  it("matches city names independent of accents and administrative prefixes", () => {
    expect(normalizeLocationName("Thành phố Hà Nội")).toBe("ha noi");
    expect(districtsForCity(cities, "Ha Noi")).toEqual([
      "Quận Ba Đình",
      "Huyện Sóc Sơn",
    ]);
  });

  it("returns no district suggestions for an unknown city", () => {
    expect(districtsForCity(cities, "Thành phố khác")).toEqual([]);
  });

  it("rejects malformed locality data", () => {
    expect(() => parseCityLocations(null)).toThrow(
      "Danh sách địa giới không hợp lệ.",
    );
  });
});
