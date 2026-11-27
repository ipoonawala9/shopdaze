import ReactMarkdown from "react-markdown";

/** Renders admin-editable Markdown. Raw HTML is never rendered (no rehype-raw). */
export function Markdown({ children }: { children: string }) {
  return (
    <ReactMarkdown
      skipHtml
      components={{
        h2: ({ children }) => <h2 className="mt-10 mb-3 text-2xl lowercase">{children}</h2>,
        p: ({ children }) => <p className="my-4 leading-relaxed text-ink/85">{children}</p>,
        ul: ({ children }) => <ul className="my-4 list-disc space-y-1.5 pl-5 text-ink/85">{children}</ul>,
        ol: ({ children }) => <ol className="my-4 list-decimal space-y-2 pl-5 text-ink/85">{children}</ol>,
        a: ({ href, children }) => <a href={href} className="text-pink-deep underline underline-offset-2">{children}</a>,
        em: ({ children }) => <em className="text-sm not-italic text-muted">{children}</em>,
        strong: ({ children }) => <strong className="font-semibold text-ink">{children}</strong>,
      }}
    >
      {children}
    </ReactMarkdown>
  );
}
