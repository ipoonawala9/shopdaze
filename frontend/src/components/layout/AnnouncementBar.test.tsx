import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { AnnouncementBar } from "./AnnouncementBar";

describe("AnnouncementBar", () => {
  it("hiddenWhenNull", () => {
    const { container } = render(<AnnouncementBar announcement={null} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("showsTheText", () => {
    render(<AnnouncementBar announcement={{ enabled: true, text: "free shipping this weekend" }} />);
    expect(screen.getByText("free shipping this weekend")).toBeInTheDocument();
  });
});
