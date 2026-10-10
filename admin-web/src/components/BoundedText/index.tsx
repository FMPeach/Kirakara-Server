import type { CSSProperties, ReactNode } from 'react';
import { Tag, Tooltip, Typography } from 'antd';
import type { TagProps } from 'antd';
import styles from './index.module.css';

type TextTone = 'secondary' | 'success' | 'warning' | 'danger';

interface BoundedTextProps {
  className?: string;
  code?: boolean;
  fallback?: string;
  fontSize?: CSSProperties['fontSize'];
  strong?: boolean;
  tooltip?: boolean | string;
  type?: TextTone;
  value?: string | number | null;
}

interface BoundedTextStackProps {
  children: ReactNode;
  gap?: number;
}

interface BoundedTagProps extends Omit<TagProps, 'children' | 'title'> {
  text: string;
  tooltip?: string;
}

function displayValue(value: BoundedTextProps['value'], fallback: string): string {
  if (value === null || value === undefined || value === '') {
    return fallback;
  }
  return String(value);
}

export function BoundedText({
  className,
  code,
  fallback = '—',
  fontSize,
  strong,
  tooltip = true,
  type,
  value,
}: BoundedTextProps) {
  const text = displayValue(value, fallback);
  const tooltipTitle = typeof tooltip === 'string' ? tooltip : text;

  return (
    <Typography.Text
      className={[styles.text, className].filter(Boolean).join(' ')}
      code={code}
      ellipsis={tooltip ? { tooltip: tooltipTitle } : true}
      strong={strong}
      style={{ fontSize }}
      type={type}
    >
      {text}
    </Typography.Text>
  );
}

export function BoundedHeading({
  value,
  fallback,
}: Pick<BoundedTextProps, 'value' | 'fallback'>) {
  return <BoundedText className={styles.heading} fallback={fallback} value={value} />;
}

export function BoundedTextStack({ children, gap = 0 }: BoundedTextStackProps) {
  return (
    <div className={styles.stack} style={{ gap }}>
      {children}
    </div>
  );
}

export function BoundedTag({ text, tooltip, ...tagProps }: BoundedTagProps) {
  return (
    <Tooltip title={tooltip ?? text}>
      <Tag {...tagProps} className={[styles.tag, tagProps.className].filter(Boolean).join(' ')}>
        {text}
      </Tag>
    </Tooltip>
  );
}

export function BoundedTagList({ children }: { children: ReactNode }) {
  return <div className={styles.tagList}>{children}</div>;
}
