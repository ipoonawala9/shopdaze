"use client";

import { type ComponentProps, useEffect } from "react";
import { useMenu } from "@/lib/menu-store";
import ErrorPage from "../error";

/**
 * The same error page, inside the shop's header and footer: an error boundary renders within its own segment's layout. On
 * the home page it replaces the hero, so it asks the header not to be see-through.
 */
export default function ShopError(props: ComponentProps<typeof ErrorPage>) {
  const setPlainTop = useMenu((s) => s.setPlainTop);
  useEffect(() => {
    setPlainTop(true);
    return () => setPlainTop(false);
  }, [setPlainTop]);
  return <ErrorPage {...props} />;
}
