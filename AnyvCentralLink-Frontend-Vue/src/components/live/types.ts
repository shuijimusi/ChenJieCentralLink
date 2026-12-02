import type { VNodeChild } from 'vue';

export interface CrudField {
  name: string;
  label: string;
  type?: 'text' | 'number' | 'textarea' | 'select';
  options?: { label: string; value: string | number }[];
  required?: boolean;
  placeholder?: string;
}

/** 列定义：与 React 版 antd ColumnsType 的常用字段一一对应。 */
export interface CrudColumn {
  title: string;
  dataIndex?: string;
  key?: string;
  width?: number;
  ellipsis?: boolean;
  fixed?: 'left' | 'right';
  sorter?: (a: Record<string, any>, b: Record<string, any>) => number;
  render?: (value: any, record: Record<string, any>) => VNodeChild;
}
