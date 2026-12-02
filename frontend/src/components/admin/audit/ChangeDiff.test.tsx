import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ChangeDiff, changedFields } from "./ChangeDiff";

describe("ChangeDiff", () => {
  it("listsChangedFieldsOnly", () => {
    const before = { name: "avo dress", salePricePaise: 200000, tags: ["fruit"], seo: { title: "a", note: "same" }, gone: true };
    const after = { name: "avo dress", salePricePaise: 180000, tags: ["fruit", "summer"], seo: { title: "b", note: "same" }, added: "x" };
    expect(changedFields(before, after).map((c) => c.field)).toEqual(["salePricePaise", "tags", "seo.title", "gone", "added"]);

    render(<ChangeDiff before={before} after={after} />);
    const rows = screen.getAllByRole("row").slice(1);
    expect(rows).toHaveLength(5);
    expect(screen.queryByText("name")).not.toBeInTheDocument();
    const price = rows[0];
    expect(within(price).getByText("salePricePaise")).toBeInTheDocument();
    expect(price).toHaveTextContent("200000");
    expect(price).toHaveTextContent("180000");
    expect(rows[3]).toHaveTextContent("—"); // removed: no after
  });

  it("saysWhenNothingChanged", () => {
    render(<ChangeDiff before={{ a: 1 }} after={{ a: 1 }} />);
    expect(screen.getByText("no fields changed")).toBeInTheDocument();
  });
});
