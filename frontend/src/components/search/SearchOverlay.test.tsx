import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));

import { SearchOverlay } from "./SearchOverlay";

describe("SearchOverlay", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("shows suggestions as you type and closes on Escape", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(
      new Response(JSON.stringify([{ slug: "lemonade-set", name: "Lemonade Set", image: null, salePrice: 127400 }]), {
        status: 200, headers: { "content-type": "application/json" },
      }),
    ));
    const onClose = vi.fn();
    render(<SearchOverlay open onClose={onClose} />);
    await userEvent.type(screen.getByRole("searchbox"), "le");
    expect(await screen.findByText("Lemonade Set")).toBeInTheDocument();
    expect(screen.getByText("₹1,274")).toBeInTheDocument();
    await userEvent.keyboard("{Escape}");
    expect(onClose).toHaveBeenCalled();
  });

  it("goes to the results page on Enter", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("[]", { status: 200, headers: { "content-type": "application/json" } })));
    render(<SearchOverlay open onClose={vi.fn()} />);
    await userEvent.type(screen.getByRole("searchbox"), "striped dress{Enter}");
    expect(push).toHaveBeenCalledWith("/search?q=striped+dress");
  });
});
