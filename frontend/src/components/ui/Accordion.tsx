import type { ReactNode } from "react";
import { PlusIcon } from "./Icons";

/** Native details/summary: keyboard and screen-reader friendly without extra JS. */
export function Accordion({ items }: { items: { title: string; content: ReactNode; open?: boolean }[] }) {
  return (
    <div className="divide-y divide-line border-y border-line">
      {items.map((item) => (
        <details key={item.title} className="group" open={item.open}>
          <summary className="flex cursor-pointer list-none items-center justify-between py-4 text-sm font-medium lowercase [&::-webkit-details-marker]:hidden">
            {item.title}
            <PlusIcon className="transition-transform duration-300 group-open:rotate-45" width={18} height={18} />
          </summary>
          <div className="pb-5 text-sm leading-relaxed text-muted">{item.content}</div>
        </details>
      ))}
    </div>
  );
}
