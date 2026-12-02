import { connection } from "next/server";
import { serverFetch } from "@/lib/server-api";
import type { Category } from "@/lib/types";
import { CategoriesMenu } from "./CategoriesMenu";

/** The categories menu with the shop's current categories. If the API can't be reached it still offers "shop all". */
export async function CategoriesNav({ variant }: { variant: "bar" | "drawer" }) {
  await connection();
  let categories: Category[] = [];
  try {
    categories = await serverFetch<Category[]>("/api/categories");
  } catch {
    // the menu works without the list
  }
  return <CategoriesMenu categories={categories} variant={variant} />;
}
