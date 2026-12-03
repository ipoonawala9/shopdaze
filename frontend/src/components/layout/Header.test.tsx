import { act, render, screen, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useMenu } from "@/lib/menu-store";

let pathname = "/";
vi.mock("next/navigation", () => ({ usePathname: () => pathname, useRouter: () => ({ push: vi.fn() }) }));
import { Header } from "./Header";

const show = () => render(<Header categories={<button type="button">categories</button>} />);
const overlay = () => screen.getByRole("banner").getAttribute("data-overlay");

function scrollTo(y: number) {
  Object.defineProperty(window, "scrollY", { value: y, configurable: true });
  act(() => { window.dispatchEvent(new Event("scroll")); });
}

describe("Header", () => {
  beforeEach(() => {
    pathname = "/";
    useMenu.setState({ categoriesOpen: false, plainTop: false });
    Object.defineProperty(window, "scrollY", { value: 0, configurable: true });
  });

  it("shows home, categories, collections and about, and the trademark mark", () => {
    show();
    const nav = screen.getByRole("navigation", { name: "main" });
    expect(within(nav).getAllByRole("link").map((a) => [a.textContent, a.getAttribute("href")])).toEqual([
      ["home", "/"], ["collections", "/collections"], ["about", "/about"],
    ]);
    expect(within(nav).getAllByRole("listitem").map((li) => li.textContent)).toEqual(["home", "categories", "collections", "about"]);
    expect(screen.getAllByText("™").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "search" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /bag/ })).toBeInTheDocument();
  });

  it("marksOnlyTheCurrentPage", () => {
    pathname = "/collections/whats-on-the-menu";
    show();
    expect(screen.getAllByRole("link").filter((a) => a.getAttribute("aria-current") === "page").map((a) => a.textContent)).toEqual(["collections"]);
  });

  it("seeThroughOnHomeAtTop", () => {
    show();
    expect(overlay()).toBe("true");
  });

  it("solidOffHome", () => {
    pathname = "/shop";
    show();
    expect(overlay()).toBe("false");
  });

  it("solidAfterScroll", () => {
    show();
    scrollTo(120);
    expect(overlay()).toBe("false");
    scrollTo(0);
    expect(overlay()).toBe("true");
  });

  it("solidWhenHomeHasNoHero", () => {
    show();
    act(() => useMenu.getState().setPlainTop(true));
    expect(overlay()).toBe("false");
  });

  it("solidWhileCategoriesOpen", () => {
    show();
    act(() => useMenu.getState().setCategoriesOpen(true));
    expect(overlay()).toBe("false");
  });
});
