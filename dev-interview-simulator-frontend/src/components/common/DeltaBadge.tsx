interface Props {
  value?: number;
  className?: string;
}

export const DeltaBadge = ({ value, className = '' }: Props) =>
  value && value > 0 ? (
    <span
      className={`inline-flex items-center rounded bg-success-soft px-1.5 py-px font-mono text-[11px] font-bold text-success ${className}`}
      title="Nouveau depuis ta dernière visite"
    >
      +{new Intl.NumberFormat('fr-FR').format(value)}
    </span>
  ) : null;
