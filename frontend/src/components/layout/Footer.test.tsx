import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Footer } from "./Footer";

describe("Footer", () => {
  it("has contact details, policies, instagram and the registered-company line", () => {
    render(<Footer />);
    expect(screen.getByRole("link", { name: "hey.shopdaze@gmail.com" })).toHaveAttribute("href", "mailto:hey.shopdaze@gmail.com");
    expect(screen.getByRole("link", { name: /92848 30809/ })).toHaveAttribute("href", "tel:+919284830809");
    const insta = screen.getByRole("link", { name: /instagram/i });
    expect(insta).toHaveAttribute("href", "https://www.instagram.com/shopdaze.in");
    expect(insta).toHaveAttribute("rel", "noopener noreferrer");
    for (const href of ["/policies/privacy", "/policies/returns-exchanges", "/policies/shipping", "/policies/terms"]) {
      expect(document.querySelector(`a[href="${href}"]`)).not.toBeNull();
    }
    expect(screen.getByText(/Dazé is a registered company/)).toBeInTheDocument();
  });
});
