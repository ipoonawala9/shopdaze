import { create } from "zustand";

type Menu = {
  /** The header's categories panel is open; the header turns solid while it is. */
  categoriesOpen: boolean;
  setCategoriesOpen: (open: boolean) => void;
  /** The page has nothing dark under the header even though it's the home page (the error page), so the header stays solid. */
  plainTop: boolean;
  setPlainTop: (plain: boolean) => void;
};

export const useMenu = create<Menu>((set) => ({
  categoriesOpen: false,
  setCategoriesOpen: (categoriesOpen) => set({ categoriesOpen }),
  plainTop: false,
  setPlainTop: (plainTop) => set({ plainTop }),
}));
