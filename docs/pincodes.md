# Pincode files

The address form fills in the city and state from the pincode. It reads small static files in
`frontend/public/pincodes/` (one per first two digits), so there's no outside service, API call or database
involved.

**Source:** the All India Pincode Directory, Department of Posts, Government of India, published on
[data.gov.in](https://www.data.gov.in/catalog/all-india-pincode-directory) under the Government Open Data
Licence – India. The files are derived from it: for each pincode, the most common district and state, with the
names of a few big cities tidied (for example "Gautam Buddha Nagar" becomes "Noida").

**To refresh:** download the directory CSV (it isn't kept in the repo) and run

```bash
cd frontend && node scripts/build-pincodes.mjs path/to/directory.csv public/pincodes
```

then `npx vitest run src/lib/pincodes.test.ts`. If the script stops with "unknown states", add the spelling to
`ALIASES` in `scripts/build-pincodes.mjs`.

The city is the postal district, so it's a starting point; the shopper can change it.
