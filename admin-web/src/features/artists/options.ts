export const artistTypeOptions = [
  { label: '歌手', value: 'solo' },
  { label: '组合', value: 'group' },
  { label: '社团', value: 'circle' },
  { label: '角色', value: 'character' },
  { label: '声优', value: 'voice_actor' },
  { label: '声库', value: 'vocal_synth' },
  { label: '创作者', value: 'creator' },
  { label: '乐队', value: 'band' },
  { label: '其他', value: 'other' },
];

export const artistTypeLabels = Object.fromEntries(
  artistTypeOptions.map((option) => [option.value, option.label]),
);
