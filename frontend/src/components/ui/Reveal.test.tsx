import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

vi.mock("framer-motion", async (orig) => ({
  ...(await orig<typeof import("framer-motion")>()),
  useReducedMotion: () => true,
}));

import { Reveal } from "./Reveal";

describe("Reveal", () => {
  it("renders children without motion styles when the user prefers reduced motion", () => {
    render(<Reveal><p>hello</p></Reveal>);
    const wrapper = screen.getByText("hello").parentElement!;
    expect(wrapper.getAttribute("style") ?? "").not.toMatch(/transform|opacity/);
  });
});
