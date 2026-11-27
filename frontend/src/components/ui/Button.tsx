import Link from "next/link";
import type { ButtonHTMLAttributes, ComponentProps } from "react";

type Variant = "primary" | "secondary" | "ghost" | "light" | "outlineLight";

const styles: Record<Variant, string> = {
  primary: "bg-ink text-cream hover:bg-pink-deep disabled:bg-muted/50",
  secondary: "border border-ink text-ink hover:bg-ink hover:text-cream disabled:opacity-40",
  ghost: "text-ink underline-offset-4 hover:underline disabled:opacity-40",
  light: "bg-cream text-ink hover:bg-pink",
  outlineLight: "border border-cream text-cream hover:bg-cream hover:text-ink",
};

const shape =
  "inline-flex items-center justify-center gap-2 rounded-full px-6 py-3 text-sm font-medium lowercase tracking-wide transition-colors duration-200 disabled:cursor-not-allowed";

export function Button({ variant = "primary", className = "", ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return <button className={`${shape} ${styles[variant]} ${className}`} {...props} />;
}

export function ButtonLink({ variant = "primary", className = "", ...props }: ComponentProps<typeof Link> & { variant?: Variant }) {
  return <Link className={`${shape} ${styles[variant]} ${className}`} {...props} />;
}
