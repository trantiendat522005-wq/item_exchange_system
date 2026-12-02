export const VIETNAM_LOCATIONS_URL =
  "https://provinces.open-api.vn/api/v1/?depth=2";

// Chuẩn hóa tên địa giới để so khớp dù khác dấu hoặc tiền tố.
export function normalizeLocationName(value) {
  return String(value ?? "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[đĐ]/g, (letter) => (letter === "đ" ? "d" : "D"))
    .trim()
    .toLocaleLowerCase("vi")
    .replace(/^(?:thanh pho|tinh|tp\.?)\s*/, "");
}

// Chuyển dữ liệu API địa giới thành danh sách thành phố và quận/huyện.
export function parseCityLocations(data) {
  if (!Array.isArray(data)) {
    throw new Error("Danh sách địa giới không hợp lệ.");
  }

  return data
    .filter(
      (city) =>
        typeof city?.name === "string" && Array.isArray(city.districts),
    )
    .map((city) => ({
      name: city.name.replace(/^(?:Tỉnh|Thành phố)\s+/i, ""),
      districts: city.districts
        .filter((district) => typeof district?.name === "string")
        .map((district) => district.name),
    }));
}

// Tải và kiểm tra danh sách địa giới, hỗ trợ hủy yêu cầu bằng AbortSignal.
export async function fetchCityLocations(signal) {
  const response = await fetch(VIETNAM_LOCATIONS_URL, { signal });
  if (!response.ok) {
    throw new Error("Không tải được danh sách địa giới.");
  }

  const cities = parseCityLocations(await response.json());
  if (!cities.length) {
    throw new Error("Danh sách địa giới hiện không có dữ liệu.");
  }
  return cities;
}

// Tìm các quận/huyện tương ứng với tên thành phố đã chọn.
export function districtsForCity(cities, cityName) {
  const normalizedName = normalizeLocationName(cityName);
  if (!normalizedName) return [];

  return (
    cities.find(
      (city) => normalizeLocationName(city.name) === normalizedName,
    )?.districts ?? []
  );
}
