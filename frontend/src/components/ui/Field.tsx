export function Field({
  label,
  error,
  children,
}: {
  label: string;
  error?: string;
  children: React.ReactNode;
}) {
  return (
    <label className="grid gap-2 text-sm font-medium text-body">
      <span>{label}</span>
      {children}
      {error ? <span className="text-xs font-normal text-error">{error}</span> : null}
    </label>
  );
}
