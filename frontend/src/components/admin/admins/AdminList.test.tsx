import { screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/admins" };
});

import type { AdminList as AdminListData } from "@/lib/admin/types";
import { renderAdmin } from "@/test/admin";
import { AdminList } from "./AdminList";

const data = (): AdminListData => ({
  admins: [
    { id: "me", email: "founder@daze.in", fullName: "Riya", status: "ACTIVE", mfaEnabled: true, lastSeenAt: "2026-12-01T10:00:00Z", createdAt: "2026-11-01T10:00:00Z" },
    { id: "other", email: "ops@daze.in", fullName: "Kabir", status: "ACTIVE", mfaEnabled: true, lastSeenAt: null, createdAt: "2026-11-02T10:00:00Z" },
  ],
  invites: [{ id: "inv-1", email: "new@daze.in", createdAt: "2026-12-01T09:00:00Z", expiresAt: "2026-12-04T09:00:00Z" }],
});

describe("AdminList", () => {
  it("noRemoveOnSelf", () => {
    renderAdmin(<AdminList data={data()} meId="me" onChanged={vi.fn()} />);
    const mine = screen.getByRole("listitem", { name: "founder@daze.in" });
    expect(within(mine).getByText("you")).toBeInTheDocument();
    expect(within(mine).queryByRole("button", { name: /remove/ })).not.toBeInTheDocument();
    expect(within(mine).queryByRole("button", { name: /reset 2-step verification/ })).not.toBeInTheDocument();

    const theirs = screen.getByRole("listitem", { name: "ops@daze.in" });
    expect(within(theirs).getByRole("button", { name: "remove" })).toBeInTheDocument();
    expect(within(theirs).getByRole("button", { name: "reset 2-step verification" })).toBeInTheDocument();
    expect(theirs).toHaveTextContent("never signed in");

    const invite = screen.getByRole("listitem", { name: "new@daze.in" });
    expect(within(invite).getByRole("button", { name: "revoke invite" })).toBeInTheDocument();
  });
});
