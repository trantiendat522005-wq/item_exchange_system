export const DEFAULT_MAP_CENTER = [10.7769, 106.7009];
export const DEFAULT_MAP_ZOOM = 12;

const LOCATION_COORDS = [
  ["gò vấp", [10.8387, 106.6653]],
  ["bình thạnh", [10.8038, 106.7091]],
  ["thủ đức", [10.8494, 106.7717]],
  ["quận 1", [10.7756, 106.7004]],
  ["quận 3", [10.7843, 106.6844]],
  ["quận 4", [10.7578, 106.7013]],
  ["quận 5", [10.754, 106.6634]],
  ["quận 6", [10.7481, 106.6352]],
  ["quận 7", [10.734, 106.7218]],
  ["quận 8", [10.7241, 106.6286]],
  ["quận 10", [10.7745, 106.6679]],
  ["quận 11", [10.7629, 106.6501]],
  ["quận 12", [10.8672, 106.6413]],
  ["phú nhuận", [10.7992, 106.6803]],
  ["tân bình", [10.8014, 106.6526]],
  ["tân phú", [10.7901, 106.6282]],
  ["bình tân", [10.7652, 106.6038]],
  ["bình chánh", [10.6874, 106.5939]],
  ["hóc môn", [10.8893, 106.5953]],
  ["củ chi", [11.0067, 106.5132]],
  ["nhà bè", [10.6953, 106.7049]],
  ["hà nội", [21.0285, 105.8542]],
  ["đà nẵng", [16.0544, 108.2022]],
  ["cần thơ", [10.0452, 105.7469]],
  ["hải phòng", [20.8449, 106.6881]],
  ["biên hòa", [10.9574, 106.8427]],
  ["bình dương", [10.9804, 106.6519]],
  ["vũng tàu", [10.346, 107.0843]],
  ["hồ chí minh", [10.7769, 106.7009]],
];

function seededOffset(seed, range = 0.006) {
  const num = Number(seed) || 1;
  const x = Math.sin(num * 12.9898) * 43758.5453;
  const frac = x - Math.floor(x);
  return (frac - 0.5) * 2 * range;
}

export function resolveItemCoords(item) {
  const lat = Number(item?.latitude);
  const lng = Number(item?.longitude);
  if (Number.isFinite(lat) && Number.isFinite(lng) && lat !== 0 && lng !== 0) {
    return [lat, lng];
  }

  const text = `${item?.district || ""} ${item?.city || ""}`
    .toLocaleLowerCase("vi")
    .trim();

  let base = DEFAULT_MAP_CENTER;
  for (const [keyword, coords] of LOCATION_COORDS) {
    if (text.includes(keyword)) {
      base = coords;
      break;
    }
  }

  return [
    base[0] + seededOffset(item?.itemId ?? 1, 0.015),
    base[1] + seededOffset((item?.itemId ?? 1) + 97, 0.015),
  ];
}

export function formatShortPrice(value) {
  const amount = Number(value);
  if (!Number.isFinite(amount) || amount <= 0) return "Trao đổi";
  if (amount >= 1_000_000) {
    const tr = (amount / 1_000_000).toFixed(amount % 1_000_000 === 0 ? 0 : 1);
    return `${tr}tr`;
  }
  if (amount >= 1_000) return `${Math.round(amount / 1_000)}k`;
  return `${amount}đ`;
}
