import { ShopFrame } from "@/components/layout/ShopFrame";

export default function ShopLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return <ShopFrame>{children}</ShopFrame>;
}
