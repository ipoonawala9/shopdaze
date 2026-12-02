import { create } from "zustand";

/** Whether the header's categories panel is open; the header turns solid while it is. */
export const useMenu = create<{ categoriesOpen: boolean; setCategoriesOpen: (open: boolean) => void }>((set) => ({
  categoriesOpen: false,
  setCategoriesOpen: (categoriesOpen) => set({ categoriesOpen }),
}));
