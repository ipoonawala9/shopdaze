"use client";

import { AddressFields, type AddressDraft } from "@/components/account/AddressFields";

type Props = {
  /** Null until the shopper opens it. */
  draft: AddressDraft | null;
  errors: Record<string, string>;
  onOpen: () => void;
  onChange: (update: (d: AddressDraft) => AddressDraft) => void;
};

/** The optional delivery address on the signup form. */
export function SignupAddress({ draft, errors, onOpen, onChange }: Props) {
  if (!draft) {
    return (
      <button type="button" aria-expanded="false" onClick={onOpen} className="text-sm lowercase underline underline-offset-4 hover:text-pink-deep">
        add your delivery address now (optional)
      </button>
    );
  }
  return (
    <fieldset className="space-y-4 rounded-2xl border border-line p-4">
      <legend className="px-1 text-sm lowercase">delivery address (optional)</legend>
      <AddressFields draft={draft} errors={errors} onChange={onChange} nameLabel="recipient's name" phoneLabel="recipient's mobile number" />
    </fieldset>
  );
}
