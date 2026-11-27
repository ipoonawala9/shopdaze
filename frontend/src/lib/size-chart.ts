/** Body measurements in inches, from the brand's size chart. */
export const SIZE_CHART = [
  { size: "XS", bust: 32, waist: 26, hips: 36 },
  { size: "S", bust: 34, waist: 28, hips: 38 },
  { size: "M", bust: 36, waist: 30, hips: 40 },
  { size: "L", bust: 38, waist: 32, hips: 42 },
] as const;

export const toCm = (inches: number) => Math.round(inches * 2.54);
