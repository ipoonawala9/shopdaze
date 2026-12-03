import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { CardPhotos } from "./CardPhotos";

const photos = ["/a.webp", "/b.webp", "/c.webp"];
const scrollTo = vi.fn();
const show = (p: string[] = photos) => render(<CardPhotos href="/products/avocado-set" name="Avocado Set" photos={p} alt="Avocado Set in Green" />);
const strip = () => screen.getByTestId("card-photos");
const left = () => (scrollTo.mock.calls.at(-1)?.[0] as ScrollToOptions | undefined)?.left;

describe("CardPhotos", () => {
  beforeEach(() => {
    scrollTo.mockClear();
    Element.prototype.scrollTo = scrollTo as unknown as typeof Element.prototype.scrollTo;
    Object.defineProperty(HTMLElement.prototype, "clientWidth", { value: 300, configurable: true });
  });

  it("onePhotoHasNoArrows", () => {
    const { container } = show(["/a.webp"]);
    expect(screen.queryByRole("button")).toBeNull();
    expect(container.querySelectorAll("img")).toHaveLength(1);
  });

  it("theStripIsNotAKeyboardStop", () => {
    show();
    // Chromium makes a scroll container focusable unless told otherwise, here inside an aria-hidden link
    expect(strip()).toHaveAttribute("tabindex", "-1");
    // vertical wheels over a photo still belong to the page's smooth scroll
    expect(strip()).toHaveAttribute("data-lenis-prevent-horizontal");
    expect(strip()).not.toHaveAttribute("data-lenis-prevent");
  });

  it("noPhotoShowsBlank", () => {
    const { container } = show([]);
    expect(container.querySelector("img")).toBeNull();
    expect(screen.queryByRole("button")).toBeNull();
    expect(container.querySelector("a")).toHaveAttribute("href", "/products/avocado-set");
  });

  it("arrowsDontNavigate", async () => {
    const onNavigate = vi.fn();
    render(<div onClick={onNavigate}><CardPhotos href="/products/x" name="X" photos={photos} alt="x" /></div>);
    await userEvent.click(screen.getByRole("button", { name: "next photo of X" }));
    expect(onNavigate).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "next photo of X" }).closest("a")).toBeNull();
  });

  it("nextThenPreviousMoveTheStrip", () => {
    show();
    fireEvent.click(screen.getByRole("button", { name: "next photo of Avocado Set" }));
    expect(left()).toBe(300);
    fireEvent.click(screen.getByRole("button", { name: "next photo of Avocado Set" }));
    expect(left()).toBe(600);
    fireEvent.click(screen.getByRole("button", { name: "next photo of Avocado Set" }));
    expect(left()).toBe(0); // wraps
    fireEvent.click(screen.getByRole("button", { name: "previous photo of Avocado Set" }));
    expect(left()).toBe(600);
  });

  it("laterPhotosLoadOnlyAfterInteraction", () => {
    const { container } = show();
    expect(container.querySelectorAll("img")).toHaveLength(1);
    fireEvent.touchStart(strip());
    expect(container.querySelectorAll("img")).toHaveLength(3);
  });

  it("hoverShowsSecondPhotoForMouse", () => {
    const { container } = show();
    const card = container.firstElementChild!;
    fireEvent.pointerEnter(card, { pointerType: "touch" });
    expect(scrollTo).not.toHaveBeenCalled();
    fireEvent.pointerEnter(card, { pointerType: "mouse" });
    expect(left()).toBe(300);
    fireEvent.pointerLeave(card, { pointerType: "mouse" });
    expect(left()).toBe(0);
    // once the arrows are used, leaving doesn't snap back
    fireEvent.pointerEnter(card, { pointerType: "mouse" });
    fireEvent.click(screen.getByRole("button", { name: "next photo of Avocado Set" }));
    expect(left()).toBe(600);
    fireEvent.pointerLeave(card, { pointerType: "mouse" });
    expect(left()).toBe(600);
  });
});
