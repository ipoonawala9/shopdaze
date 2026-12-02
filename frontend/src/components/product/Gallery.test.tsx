import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { Gallery } from "./Gallery";
import type { Media } from "./MediaViewer";

const media: Media[] = [
  { url: "/a.webp", alt: "front" },
  { url: "https://res.cloudinary.com/d/video/upload/v.mp4", alt: "twirl", kind: "VIDEO", posterUrl: "/poster.jpg" },
];

describe("Gallery", () => {
  it("clickingAPhotoOpensTheViewer", () => {
    vi.spyOn(HTMLMediaElement.prototype, "pause").mockImplementation(() => {});
    render(<Gallery images={media} name="Avocado Set" />);
    expect(screen.queryByRole("dialog")).toBeNull();
    fireEvent.click(screen.getAllByRole("button", { name: "view front full screen" })[0]);
    const viewer = screen.getByRole("dialog", { name: "Avocado Set" });
    expect(within(viewer).getByRole("img", { name: "front" })).toBeInTheDocument();
    fireEvent.click(within(viewer).getByRole("button", { name: "next" }));
    expect(viewer.querySelector("video")).not.toBeNull();
  });

  it("videoShowsItsPoster", () => {
    const { container } = render(<Gallery images={media} name="Avocado Set" />);
    expect(container.innerHTML).toContain("poster.jpg");
    expect(screen.getAllByRole("button", { name: "play twirl full screen" }).length).toBeGreaterThan(0);
    expect(container.querySelector("video")).toBeNull(); // plays in the viewer only
  });

  it("noMediaShowsABlankPanel", () => {
    render(<Gallery images={[]} name="Avocado Set" />);
    expect(screen.queryByRole("button")).toBeNull();
  });
});
