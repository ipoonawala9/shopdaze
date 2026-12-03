import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { type Media, MediaViewer } from "./MediaViewer";

const media: Media[] = [
  { url: "/a.webp", alt: "front" },
  { url: "https://res.cloudinary.com/d/video/upload/v.mp4", alt: "twirl", kind: "VIDEO", posterUrl: "/poster.jpg" },
  { url: "/c.webp", alt: "back", kind: "IMAGE" },
];

function Harness({ start = 0, items = media, onClosed = () => {} }: { start?: number; items?: Media[]; onClosed?: () => void }) {
  const [index, setIndex] = useState<number | null>(start);
  return <MediaViewer media={items} name="Avocado Set" index={index} onIndex={setIndex} onClose={() => { setIndex(null); onClosed(); }} />;
}
const counter = () => screen.getByText(/\d \/ \d/).textContent;

describe("MediaViewer", () => {
  beforeEach(() => {
    vi.spyOn(HTMLMediaElement.prototype, "pause").mockImplementation(() => {});
    vi.spyOn(HTMLMediaElement.prototype, "play").mockResolvedValue(undefined);
  });

  it("opensAtTheChosenItem", () => {
    render(<Harness start={2} />);
    expect(screen.getByRole("dialog", { name: "Avocado Set" })).toBeInTheDocument();
    expect(screen.getByRole("img", { name: "back" })).toBeInTheDocument();
    expect(counter()).toBe("3 / 3");
  });

  it("nextAndArrowKeysWrap", () => {
    render(<Harness start={2} />);
    fireEvent.click(screen.getByRole("button", { name: "next" }));
    expect(counter()).toBe("1 / 3");
    fireEvent.keyDown(document, { key: "ArrowLeft" });
    expect(counter()).toBe("3 / 3");
    fireEvent.keyDown(document, { key: "ArrowRight" });
    expect(counter()).toBe("1 / 3");
    fireEvent.click(screen.getByRole("button", { name: "previous" }));
    expect(counter()).toBe("3 / 3");
  });

  it("swipeMovesButAVerticalDragDoesNot", () => {
    render(<Harness />);
    const dialog = screen.getByRole("dialog");
    fireEvent.touchStart(dialog, { touches: [{ clientX: 300, clientY: 400 }] });
    fireEvent.touchEnd(dialog, { changedTouches: [{ clientX: 200, clientY: 410 }] });
    expect(counter()).toBe("2 / 3");
    fireEvent.touchStart(dialog, { touches: [{ clientX: 300, clientY: 400 }] });
    fireEvent.touchEnd(dialog, { changedTouches: [{ clientX: 250, clientY: 100 }] });
    expect(counter()).toBe("2 / 3");
  });

  it("panningAZoomedPhotoDoesNotMoveOn", () => {
    vi.stubGlobal("visualViewport", { scale: 2 });
    render(<Harness />);
    const dialog = screen.getByRole("dialog");
    fireEvent.touchStart(dialog, { touches: [{ clientX: 300, clientY: 400 }] });
    fireEvent.touchEnd(dialog, { changedTouches: [{ clientX: 200, clientY: 410 }] });
    expect(counter()).toBe("1 / 3");
    vi.unstubAllGlobals();
  });

  it("escapeCloses", () => {
    const onClosed = vi.fn();
    render(<Harness onClosed={onClosed} />);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClosed).toHaveBeenCalled();
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("closeButtonCloses", () => {
    render(<Harness />);
    fireEvent.click(screen.getByRole("button", { name: "close" }));
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("videoPlaysInViewer", () => {
    render(<Harness start={1} />);
    const video = document.querySelector("video")!;
    expect(video).toHaveAttribute("controls");
    expect(video).toHaveAttribute("playsinline");
    expect(video).toHaveAttribute("poster", "/poster.jpg");
    expect(video).toHaveAttribute("src", media[1].url);
    fireEvent.click(screen.getByRole("button", { name: "next" }));
    expect(HTMLMediaElement.prototype.pause).toHaveBeenCalled();
    expect(document.querySelector("video")).toBeNull();
  });

  it("oneItemHasNoArrows", () => {
    render(<Harness items={[media[0]]} />);
    expect(screen.queryByRole("button", { name: "next" })).toBeNull();
    expect(screen.queryByText(/1 \/ 1/)).toBeNull();
  });
});
