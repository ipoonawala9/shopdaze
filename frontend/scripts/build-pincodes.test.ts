import { describe, expect, it } from "vitest";
import { buildPincodes } from "./build-pincodes.mjs";

const csv = (rows: string[]) => ["CircleName,RegionName,DivisionName,OfficeName,Pincode,OfficeType,Delivery,District,StateName", ...rows].join("\r\n");
const row = (pin: string, district: string, state: string) => `C,R,D,"Office, S.O",${pin},SO,Delivery,${district},${state}`;

describe("buildPincodes", () => {
  it("mostCommonDistrictWins", () => {
    const { files, total } = buildPincodes(csv([
      row("411037", "PUNE", "MAHARASHTRA"), row("411037", "PUNE", "MAHARASHTRA"), row("411037", "SATARA", "MAHARASHTRA"),
      row("400050", "MUMBAI", "MAHARASHTRA"), row("500001", "B TOWN", "TELANGANA"), row("500001", "A TOWN", "TELANGANA"),
    ]));
    expect(files["41"]).toEqual({ "411037": ["Pune", "Maharashtra"] });
    expect(files["40"]).toEqual({ "400050": ["Mumbai", "Maharashtra"] });
    expect(files["50"]["500001"][0]).toBe("A Town"); // a tie goes alphabetically
    expect(total).toBe(3);
  });

  it("tidiesCitiesAndStates", () => {
    const { files } = buildPincodes(csv([
      row("400053", "MUMBAI SUBURBAN", "Maharashtra"), row("560001", "BENGALURU URBAN", "KARNATAKA"), row("560002", "Bangalore", "KARNATAKA"),
      row("122001", "GURGAON", "HARYANA"), row("201301", "GAUTAM BUDDHA NAGAR", "UTTAR PRADESH"), row("110001", "NEW DELHI", "DELHI"),
      row("110085", "NORTH WEST DELHI", "DELHI"), row("380001", "AHMADABAD", "GUJARAT"), row("781001", "KAMRUP METRO", "ASSAM"),
      row("751001", "KHORDHA", "ORISSA"), row("605001", "PONDICHERRY", "PONDICHERRY"), row("492001", "RAIPUR", "CHATTISGARH"),
      row("248001", "DEHRADUN", "UTTARANCHAL"), row("180001", "JAMMU", "JAMMU & KASHMIR"), row("194101", "LEH", "JAMMU & KASHMIR"),
      row("744101", "SOUTH ANDAMAN", "ANDAMAN & NICOBAR ISLANDS"), row("396210", "DAMAN", "DAMAN & DIU"), row("396230", "DADRA & NAGAR HAVELI", "DADRA & NAGAR HAVELI"),
      row("793001", "EAST KHASI HILLS", "Megalaya"), row("744102", "SOUTH ANDAMAN", "Andaman and Nico.In."), row("396235", "DADRA", "Dadra and Nagar Hav."),
      row("400050", "MUMBAI SUBUEBAN", "Maharashtra"), row("160017", "CHANDIGHAR", "Chandigarh"), row("402201", "RAIGARH(MH)", "Maharashtra"),
      row("605002", "PONDICHERRY", "Tamil Nadu"), row("609602", "KARAIKAL", "Tamil Nadu"),
      row("700124", "NORTH 24 PARGANAS", "WEST BENGAL"),
    ]));
    const at = (pin: string) => files[pin.slice(0, 2)][pin];
    expect(at("400053")).toEqual(["Mumbai", "Maharashtra"]);
    expect(at("560001")[0]).toBe("Bengaluru");
    expect(at("560002")[0]).toBe("Bengaluru");
    expect(at("122001")[0]).toBe("Gurugram");
    expect(at("201301")[0]).toBe("Noida");
    expect(at("110001")).toEqual(["Delhi", "Delhi"]);
    expect(at("110085")).toEqual(["Delhi", "Delhi"]);
    expect(at("380001")[0]).toBe("Ahmedabad");
    expect(at("781001")[0]).toBe("Guwahati");
    expect(at("751001")[1]).toBe("Odisha");
    expect(at("605001")[1]).toBe("Puducherry");
    expect(at("492001")[1]).toBe("Chhattisgarh");
    expect(at("248001")[1]).toBe("Uttarakhand");
    expect(at("180001")[1]).toBe("Jammu and Kashmir");
    expect(at("194101")).toEqual(["Leh", "Ladakh"]);
    expect(at("744101")[1]).toBe("Andaman and Nicobar Islands");
    expect(at("396210")[1]).toBe("Dadra and Nagar Haveli and Daman and Diu");
    expect(at("396230")[1]).toBe("Dadra and Nagar Haveli and Daman and Diu");
    expect(at("793001")[1]).toBe("Meghalaya"); // the directory's own spellings
    expect(at("744102")[1]).toBe("Andaman and Nicobar Islands");
    expect(at("396235")[1]).toBe("Dadra and Nagar Haveli and Daman and Diu");
    expect(at("400050")[0]).toBe("Mumbai");
    expect(at("160017")[0]).toBe("Chandigarh");
    expect(at("402201")[0]).toBe("Raigarh");
    expect(at("605002")).toEqual(["Puducherry", "Puducherry"]);
    expect(at("609602")).toEqual(["Karaikal", "Puducherry"]);
    expect(at("700124")).toEqual(["North 24 Parganas", "West Bengal"]);
  });

  it("cleansDirectoryNoise", () => {
    const { files } = buildPincodes(csv([
      row("799011", "AGARTALA\uFFFD", "TRIPURA"), row("177001", "HAMIRPURHP", "HIMACHAL PRADESH"), row("174001", "BILASPUR HP", "HIMACHAL PRADESH"),
      row("495001", "BILASPURCGH", "CHHATTISGARH"), row("422001", "MALEGAON", "MAHARASHTRA"), row("507101", "KOTHAGUDEM COLLS", "TELANGANA"),
      row("211001", "PRAYAGRAJ ALLAHABAD", "UTTAR PRADESH"), row("208001", "KANPUR NAGAR", "UTTAR PRADESH"), row("380002", "AHMEDABAD CITY", "GUJARAT"),
    ]));
    expect(Object.values(files).flatMap((f) => Object.values(f).map(([city]) => city)).sort()).toEqual(
      ["Agartala", "Ahmedabad", "Bilaspur", "Bilaspur", "Hamirpur", "Kanpur", "Kothagudem", "Nashik", "Prayagraj"]);
  });

  it("leavesOutAStateThatDoesNotBelongThere", () => {
    const many = (prefix: string, n: number, district: string, state: string) =>
      Array.from({ length: n }, (_, i) => row(`${prefix}${String(i).padStart(6 - prefix.length, "0")}`, district, state));
    const { files, dropped } = buildPincodes(csv([
      ...many("700", 20, "KOLKATA", "WEST BENGAL"), row("700107", "KOLKATA", "ANDAMAN & NICOBAR ISLANDS"),
      ...many("701", 120, "X", "WEST BENGAL"), row("707004", "KOHIMA", "NAGALAND"),
      ...many("673", 20, "KOZHIKODE", "KERALA"), row("673310", "MAHE", "KERALA"), // an enclave that really is there
    ]));
    expect(files["70"]["700107"]).toBeUndefined();
    expect(files["70"]["707004"]).toBeUndefined();
    expect(dropped).toEqual(["700107", "707004"]);
    expect(files["67"]["673310"]).toEqual(["Mahe", "Puducherry"]);
  });

  it("unknownStateStops", () => {
    expect(() => buildPincodes(csv([row("411037", "PUNE", "ATLANTIS")]))).toThrow(/ATLANTIS/);
  });

  it("skipsRowsWithoutAPincodeOrDistrict", () => {
    expect(buildPincodes(csv([row("", "PUNE", "MAHARASHTRA"), row("411037", "NA", "MAHARASHTRA"), row("411038", "PUNE", "MAHARASHTRA")])).total).toBe(1);
  });
});
