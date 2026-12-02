import { readdirSync } from "node:fs";
import { describe, expect, it } from "vitest";
import RootError from "../error";
import ShopError from "./error";

describe("shop error page", () => {
  it("is the same page, inside the shop's layout", () => {
    expect(ShopError).toBe(RootError);
    // next to (shop)/layout.tsx, so Next renders it inside the header and footer
    expect(readdirSync("src/app/(shop)")).toEqual(expect.arrayContaining(["layout.tsx", "error.tsx"]));
  });
});
