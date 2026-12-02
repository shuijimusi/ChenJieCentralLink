import { ref } from 'vue';

type ListQuery = { page?: number; pageSize?: number } & Record<string, unknown>;
type ListResult<T> = { list: T[]; total: number };

/** 通用分页列表：与 React 版 useListData 行为一致。 */
export function useListData<T>(
  fetcher: (query: ListQuery) => Promise<ListResult<T>>,
  params: () => Record<string, unknown> = () => ({}),
  initialPageSize = 10,
) {
  const rows = ref<T[]>([]);
  const total = ref(0);
  const loading = ref(false);
  const page = ref(1);
  const pageSize = ref(initialPageSize);

  const load = async () => {
    loading.value = true;
    try {
      const res = await fetcher({ page: page.value, pageSize: pageSize.value, ...params() });
      rows.value = res.list;
      total.value = res.total;
    } finally {
      loading.value = false;
    }
  };

  return { rows, total, loading, page, pageSize, reload: load };
}
