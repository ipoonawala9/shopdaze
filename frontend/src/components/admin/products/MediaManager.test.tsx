import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/products/p-1" };
});

import type { ImageView } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { MediaManager } from "./MediaManager";

/** Stands in for the browser's XMLHttpRequest so each upload can be driven by hand. */
class FakeXhr {
  static all: FakeXhr[] = [];
  upload: { onprogress: ((e: { lengthComputable: boolean; loaded: number; total: number }) => void) | null } = { onprogress: null };
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
  onabort: (() => void) | null = null;
  aborted = false;
  status = 0;
  responseText = "";
  withCredentials = false;
  url = "";
  body: FormData | null = null;
  open(_method: string, url: string) {
    this.url = url;
  }
  send(body: FormData) {
    this.body = body;
    FakeXhr.all.push(this);
  }
  abort() {
    this.aborted = true;
    this.onabort?.();
  }
  setRequestHeader() {
    throw new Error("uploads to Cloudinary send no extra headers");
  }
  progress(loaded: number, total: number) {
    this.upload.onprogress?.({ lengthComputable: true, loaded, total });
  }
  respond(status: number, body: unknown) {
    this.status = status;
    this.responseText = JSON.stringify(body);
    this.onload?.();
  }
  succeed(id: string, format = "jpg") {
    this.respond(200, { public_id: `daze/products/${id}`, version: 3, format, signature: `sig-${id}` });
  }
}

const ticket = (kind: string, maxBytes = 10 * 1024 * 1024) => ({
  uploadUrl: kind === "VIDEO" ? "https://api.cloudinary.com/v1_1/daze/video/upload" : "https://api.cloudinary.com/v1_1/daze/image/upload",
  apiKey: "key", timestamp: 1764583200, folder: "daze/products", allowedFormats: kind === "VIDEO" ? "mp4,mov,webm" : "jpg,jpeg,png,webp,heic",
  signature: "s", maxBytes, kind,
});

const image = (id: string, alt: string, sortOrder: number, kind = "IMAGE"): ImageView => ({
  id, url: `https://res.cloudinary.com/daze/image/upload/${id}.jpg`, alt, sortOrder, kind,
  posterUrl: kind === "VIDEO" ? `https://res.cloudinary.com/daze/video/upload/so_0/${id}.jpg` : null,
});

const jpg = (name: string, bytes = 16) => new File([new Uint8Array(bytes)], name, { type: "image/jpeg" });

function ticketRoutes(maxBytes?: number) {
  return {
    "POST /api/admin/uploads/product-media": (_u: string, init: RequestInit & { body?: string }) =>
      json(200, ticket(JSON.parse(init.body ?? "{}").kind, maxBytes)),
  };
}

function setup(media: ImageView[] = []) {
  return renderAdmin(<MediaManager productId="p-1" productName="avocado set" initialMedia={media} />);
}

describe("MediaManager", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    FakeXhr.all = [];
    vi.stubGlobal("XMLHttpRequest", FakeXhr);
    vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: () => "blob:preview", revokeObjectURL: () => {} }));
  });
  afterEach(() => vi.unstubAllGlobals());

  it("uploadsSeveralFilesInParallelWithProgress", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch(ticketRoutes());
    setup();

    await user.upload(screen.getByLabelText("add photos or videos"), ["a", "b", "c", "d"].map((n) => jpg(`${n}.jpg`)));

    // At most three at a time; each file has its own ticket.
    await waitFor(() => expect(FakeXhr.all).toHaveLength(3));
    expect(sent(fetchMock, "POST", "/api/admin/uploads/product-media")).toHaveLength(3);
    expect(FakeXhr.all[0].body?.get("signature")).toBe("s");
    expect(FakeXhr.all[0].body?.get("api_key")).toBe("key");

    FakeXhr.all[1].progress(50, 100);
    expect(await screen.findByRole("progressbar", { name: "uploading b.jpg" })).toHaveAttribute("aria-valuenow", "50");
    expect(screen.getByRole("progressbar", { name: "uploading a.jpg" })).toHaveAttribute("aria-valuenow", "0");

    FakeXhr.all[0].succeed("a");
    await waitFor(() => expect(FakeXhr.all).toHaveLength(4));
    expect(await screen.findByLabelText("description for a.jpg")).toHaveValue("avocado set — photo 1");
    expect(screen.getByRole("progressbar", { name: "uploading d.jpg" })).toBeInTheDocument();
  });

  it("oneFailureDoesNotStopOthers", async () => {
    const user = userEvent.setup();
    routeFetch(ticketRoutes());
    setup();

    await user.upload(screen.getByLabelText("add photos or videos"), [jpg("a.jpg"), jpg("b.jpg")]);
    await waitFor(() => expect(FakeXhr.all).toHaveLength(2));
    FakeXhr.all[0].respond(400, { error: { message: "Invalid image file" } });
    FakeXhr.all[1].succeed("b");

    const failed = await screen.findByRole("listitem", { name: "a.jpg" });
    expect(within(failed).getByText(/couldn't upload a\.jpg/)).toBeInTheDocument();
    expect(await screen.findByLabelText("description for b.jpg")).toHaveValue("avocado set — photo 2");
  });

  it("videoUsesVideoTicket", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      ...ticketRoutes(),
      "POST /api/admin/products/p-1/images": () => json(200, [image("i1", "avocado set — photo 1", 0), image("v1", "avocado set — video 1", 1, "VIDEO")]),
    });
    setup([image("i1", "avocado set — photo 1", 0)]);

    await user.upload(screen.getByLabelText("add photos or videos"), new File([new Uint8Array(64)], "twirl.mp4", { type: "video/mp4" }));
    await waitFor(() => expect(FakeXhr.all).toHaveLength(1));
    expect(sent(fetchMock, "POST", "/api/admin/uploads/product-media")[0]).toEqual({ kind: "VIDEO" });
    expect(FakeXhr.all[0].url).toBe("https://api.cloudinary.com/v1_1/daze/video/upload");
    FakeXhr.all[0].succeed("v1", "mp4");

    expect(await screen.findByLabelText("description for twirl.mp4")).toHaveValue("avocado set — video 1");
    await user.click(screen.getByRole("button", { name: "add twirl.mp4" }));
    await waitFor(() => expect(sent(fetchMock, "POST", "/api/admin/products/p-1/images")).toHaveLength(1));
    expect(sent(fetchMock, "POST", "/api/admin/products/p-1/images")[0]).toEqual({
      image: { publicId: "daze/products/v1", version: 3, format: "mp4", signature: "sig-v1" }, alt: "avocado set — video 1", kind: "VIDEO",
    });
    // The saved video shows its poster with a play mark.
    const saved = await screen.findByRole("listitem", { name: "avocado set — video 1" });
    expect(within(saved).getByText("video")).toBeInTheDocument();
  });

  it("oversizeRefusedBeforeUpload", async () => {
    const user = userEvent.setup();
    routeFetch(ticketRoutes(1024));
    setup();

    await user.upload(screen.getByLabelText("add photos or videos"), [jpg("huge.jpg", 4096), jpg("small.jpg", 10)]);
    const refused = await screen.findByRole("listitem", { name: "huge.jpg" });
    expect(within(refused).getByText(/over the 1 KB limit/)).toBeInTheDocument();
    await waitFor(() => expect(FakeXhr.all).toHaveLength(1));
    expect((FakeXhr.all[0].body?.get("file") as File).name).toBe("small.jpg");
  });

  it("leavingStopsUploadsAndFreesPreviews", async () => {
    const user = userEvent.setup();
    let n = 0;
    const revoke = vi.fn();
    vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: () => `blob:preview-${++n}`, revokeObjectURL: revoke }));
    const fetchMock = routeFetch(ticketRoutes());
    const { unmount } = setup();

    await user.upload(screen.getByLabelText("add photos or videos"), ["a", "b", "c", "d"].map((x) => jpg(`${x}.jpg`)));
    await waitFor(() => expect(FakeXhr.all).toHaveLength(3));
    FakeXhr.all[0].progress(30, 100);

    unmount();

    // The three in flight are cancelled, the waiting one never starts, and every preview is freed.
    expect(FakeXhr.all.map((x) => x.aborted)).toEqual([true, true, true]);
    await new Promise((r) => setTimeout(r, 50));
    expect(FakeXhr.all).toHaveLength(3);
    expect(sent(fetchMock, "POST", "/api/admin/uploads/product-media")).toHaveLength(3);
    expect(revoke.mock.calls.map(([u]) => u).sort()).toEqual(["blob:preview-1", "blob:preview-2", "blob:preview-3", "blob:preview-4"]);
  });

  it("altRequiredBeforeAdd", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      ...ticketRoutes(),
      "POST /api/admin/products/p-1/images": () => json(200, [image("a", "green set, front", 0)]),
    });
    setup();

    await user.upload(screen.getByLabelText("add photos or videos"), jpg("a.jpg"));
    await waitFor(() => expect(FakeXhr.all).toHaveLength(1));
    FakeXhr.all[0].succeed("a");

    const alt = await screen.findByLabelText("description for a.jpg");
    const add = screen.getByRole("button", { name: "add a.jpg" });
    await user.clear(alt);
    expect(add).toBeDisabled();
    await user.type(alt, "green set, front");
    expect(add).toBeEnabled();
    await user.click(add);
    await waitFor(() => expect(sent(fetchMock, "POST", "/api/admin/products/p-1/images")).toHaveLength(1));
    expect((sent(fetchMock, "POST", "/api/admin/products/p-1/images")[0] as { alt: string }).alt).toBe("green set, front");
  });

  it("moveDownReordersAndSaves", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "PUT /api/admin/products/p-1/images/order": () => json(200, [image("b", "back", 0), image("a", "front", 1), image("c", "detail", 2)]),
    });
    setup([image("a", "front", 0), image("b", "back", 1), image("c", "detail", 2)]);

    await user.click(screen.getByRole("button", { name: "move front down" }));
    await waitFor(() => expect(sent(fetchMock, "PUT", "/api/admin/products/p-1/images/order")).toEqual([{ imageIds: ["b", "a", "c"] }]));
    const names = screen.getAllByRole("listitem").map((li) => li.getAttribute("aria-label"));
    expect(names).toEqual(["back", "front", "detail"]);
    expect(screen.getByRole("button", { name: "move back up" })).toBeDisabled();
  });
});
