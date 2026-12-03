import { act, fireEvent, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useMenu } from "@/lib/menu-store";
import type { Category } from "@/lib/types";

let pathname = "/";
vi.mock("next/navigation", () => ({ usePathname: () => pathname }));
import { CategoriesMenu } from "./CategoriesMenu";

const categories: Category[] = [
  { slug: "sets", name: "sets", imageUrl: "/lifestyle/cat-sets.webp", productCount: 3 },
  { slug: "dresses", name: "dresses", imageUrl: "/lifestyle/cat-dresses.webp", productCount: 2 },
  { slug: "shoes", name: "shoes", imageUrl: null, productCount: 0 },
];

const toggle = () => screen.getByRole("button", { name: "categories" });
const panel = () => screen.queryByRole("region", { name: "categories" });

describe("CategoriesMenu", () => {
  beforeEach(() => {
    pathname = "/";
    useMenu.setState({ categoriesOpen: false });
  });

  afterEach(() => vi.useRealTimers());

  it("listsCategoriesWithProductsOnly", async () => {
    render(<CategoriesMenu categories={categories} variant="bar" />);
    expect(panel()).toBeNull();
    await userEvent.click(toggle());
    const inside = within(panel()!);
    expect(inside.getByRole("link", { name: "shop all" })).toHaveAttribute("href", "/shop");
    expect(inside.getAllByRole("link", { name: /sets/ })[0]).toHaveAttribute("href", "/shop/sets");
    expect(inside.getByRole("link", { name: "see all categories" })).toHaveAttribute("href", "/categories");
    expect(inside.queryByRole("link", { name: /shoes/ })).toBeNull();
  });

  it("hoverOpensForMouseOnly", () => {
    render(<CategoriesMenu categories={categories} variant="bar" />);
    fireEvent.pointerEnter(toggle(), { pointerType: "touch" });
    expect(panel()).toBeNull();
    fireEvent.pointerEnter(toggle(), { pointerType: "mouse" });
    expect(panel()).not.toBeNull();
    expect(useMenu.getState().categoriesOpen).toBe(true);
  });

  it("movingIntoThePanelKeepsItOpen", () => {
    vi.useFakeTimers();
    render(<CategoriesMenu categories={categories} variant="bar" />);
    fireEvent.pointerEnter(toggle(), { pointerType: "mouse" });
    fireEvent.pointerLeave(toggle(), { pointerType: "mouse" });
    act(() => vi.advanceTimersByTime(100));
    fireEvent.pointerEnter(panel()!, { pointerType: "mouse" });
    act(() => vi.advanceTimersByTime(1_000));
    expect(panel()).not.toBeNull();
    fireEvent.pointerLeave(panel()!, { pointerType: "mouse" });
    act(() => vi.advanceTimersByTime(299));
    expect(panel()).not.toBeNull();
    act(() => vi.advanceTimersByTime(1));
    expect(panel()).toBeNull();
  });

  it("clickOpensEscapeClosesAndRefocuses", async () => {
    const user = userEvent.setup();
    render(<CategoriesMenu categories={categories} variant="bar" />);
    toggle().focus();
    await user.keyboard("{Enter}");
    expect(toggle()).toHaveAttribute("aria-expanded", "true");
    await user.tab();
    expect(panel()!.contains(document.activeElement)).toBe(true);
    await user.keyboard("{Escape}");
    expect(panel()).toBeNull();
    expect(document.activeElement).toBe(toggle());
  });

  it("tapOutsideCloses", async () => {
    render(<div><CategoriesMenu categories={categories} variant="bar" /><p>page</p></div>);
    await userEvent.click(toggle());
    fireEvent.pointerDown(within(panel()!).getByRole("link", { name: "shop all" }), { pointerType: "touch" });
    expect(panel()).not.toBeNull();
    fireEvent.pointerDown(screen.getByText("page"), { pointerType: "touch" }); // nothing there takes focus
    expect(panel()).toBeNull();
  });

  it("escapeClosesAHoverOpenedPanel", () => {
    render(<CategoriesMenu categories={categories} variant="bar" />);
    fireEvent.pointerEnter(toggle(), { pointerType: "mouse" });
    expect(panel()).not.toBeNull();
    fireEvent.keyDown(document.body, { key: "Escape" });
    expect(panel()).toBeNull();
    expect(document.activeElement).toBe(document.body); // focus wasn't in the menu, so it isn't moved there
  });

  it("theHoverAreaReachesThePanel", () => {
    render(<CategoriesMenu categories={categories} variant="bar" />);
    expect(toggle().className).toContain("h-full");
    expect(toggle().parentElement!.className).toContain("h-[var(--header-h)]");
  });

  it("clickAfterHoverDoesNotCloseIt", async () => {
    // a mouse click on the button always follows its own pointer-enter
    render(<CategoriesMenu categories={categories} variant="bar" />);
    await userEvent.click(toggle());
    expect(panel()).not.toBeNull();
  });

  it("followingALinkCloses", async () => {
    render(<CategoriesMenu categories={categories} variant="bar" />);
    await userEvent.click(toggle());
    fireEvent.click(within(panel()!).getByRole("link", { name: "shop all" }));
    expect(panel()).toBeNull();
  });

  it("aRouteChangeCloses", async () => {
    const { rerender } = render(<CategoriesMenu categories={categories} variant="bar" />);
    await userEvent.click(toggle());
    pathname = "/shop";
    rerender(<CategoriesMenu categories={categories} variant="bar" />);
    expect(panel()).toBeNull();
  });

  it("noCategoriesStillOffersShopAll", async () => {
    render(<CategoriesMenu categories={[]} variant="bar" />);
    await userEvent.click(toggle());
    expect(within(panel()!).getAllByRole("link").map((a) => a.textContent)).toEqual(["shop all", "see all categories"]);
  });
});
