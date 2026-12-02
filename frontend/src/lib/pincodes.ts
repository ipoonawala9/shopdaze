type Pins = Record<string, [city: string, state: string]>;

const loaded = new Map<string, Promise<Pins>>();

function load(prefix: string): Promise<Pins> {
  const known = loaded.get(prefix);
  if (known) return known;
  const pins = fetch(`/pincodes/${prefix}.json`).then((res) => {
    if (!res.ok) throw new Error(`pincodes ${res.status}`);
    return res.json() as Promise<Pins>;
  });
  loaded.set(prefix, pins);
  pins.catch(() => loaded.delete(prefix)); // try again next time
  return pins;
}

/** The city (postal district) and state for a pincode, or null when it's unknown or can't be looked up. */
export async function lookupPincode(pin: string): Promise<{ city: string; state: string } | null> {
  if (!/^[1-9]\d{5}$/.test(pin)) return null;
  try {
    const found = (await load(pin.slice(0, 2)))[pin];
    return found ? { city: found[0], state: found[1] } : null;
  } catch {
    return null;
  }
}
