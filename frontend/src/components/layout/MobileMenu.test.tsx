import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({ usePathname: () => "/" }));
import { CategoriesMenu } from "./CategoriesMenu";
import { MobileMenu } from "./MobileMenu";

const categories = [{ slug: "tops", name: "tops", imageUrl: null, productCount: 2 }];

describe("MobileMenu", () => {
  it("categoriesAccordionListsLinks", async () => {
    render(<MobileMenu open onClose={() => {}} categories={<CategoriesMenu categories={categories} variant="drawer" />} />);
    const button = screen.getByRole("button", { name: "categories" });
    expect(screen.queryByRole("link", { name: "tops" })).toBeNull();
    await userEvent.click(button);
    expect(button).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByRole("link", { name: "tops" })).toHaveAttribute("href", "/shop/tops");
    expect(screen.getByRole("link", { name: "shop all" })).toHaveAttribute("href", "/shop");
    expect(screen.getByRole("link", { name: "collections" })).toHaveAttribute("href", "/collections");
  });

  it("linkClosesTheDrawer", async () => {
    const onClose = vi.fn();
    render(<MobileMenu open onClose={onClose} categories={<CategoriesMenu categories={categories} variant="drawer" />} />);
    await userEvent.click(screen.getByRole("button", { name: "categories" }));
    fireEvent.click(screen.getByRole("link", { name: "tops" }));
    expect(onClose).toHaveBeenCalled();
  });
});
