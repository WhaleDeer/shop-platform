import { codeToText, regionData } from 'element-china-area-data'

export interface AreaOption {
  value: string
  label: string
  children?: AreaOption[]
}

interface RawAreaNode {
  value: string
  label?: string
  children?: RawAreaNode[]
}

function normalize(nodes: RawAreaNode[]): AreaOption[] {
  return nodes.map((node) => {
    const label = node.label || codeToText[node.value] || node.value
    return {
      value: label,
      label,
      children: node.children?.length ? normalize(node.children) : undefined,
    }
  })
}

export const provinceOptions: AreaOption[] = normalize(regionData as RawAreaNode[])

const provinceMap = new Map(provinceOptions.map((item) => [item.value, item]))

export function citiesOf(provinceLabel: string): AreaOption[] {
  return provinceMap.get(provinceLabel)?.children ?? []
}

export function districtsOf(provinceLabel: string, cityLabel: string): AreaOption[] {
  const city = citiesOf(provinceLabel).find((item) => item.value === cityLabel)
  return city?.children ?? []
}

/** 编辑旧地址时保留数据集里不存在的历史行政区值，避免下拉静默丢失。 */
export function ensureOption(options: AreaOption[], currentValue: string): AreaOption[] {
  if (!currentValue || options.some((item) => item.value === currentValue)) {
    return options
  }
  return [{ value: currentValue, label: currentValue }, ...options]
}
