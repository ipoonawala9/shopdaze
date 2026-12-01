import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Markdown } from "./Markdown";

describe("Markdown", () => {
  it("scriptTagIsNotRendered", () => {
    const { container } = render(<Markdown>{"hello\n\n<script>window.pwned = true</script>\n\n<img src=x onerror=alert(1)>"}</Markdown>);
    expect(container.querySelector("script")).toBeNull();
    expect(container.querySelector("img")).toBeNull();
    expect(container.innerHTML).not.toContain("onerror");
    expect(screen.getByText("hello")).toBeInTheDocument();
  });

  it("javascriptLinkIsNeutralised", () => {
    render(<Markdown>{"[click me](javascript:alert(1)) and [mail](mailto:hey.shopdaze@gmail.com) and [shop](/shop)"}</Markdown>);
    const bad = screen.getByText("click me").closest("a");
    expect(bad?.getAttribute("href") ?? "").not.toMatch(/javascript:/i);
    expect(screen.getByText("mail").closest("a")).toHaveAttribute("href", "mailto:hey.shopdaze@gmail.com");
    expect(screen.getByText("shop").closest("a")).toHaveAttribute("href", "/shop");
  });
});
