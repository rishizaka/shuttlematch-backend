-- セットを開始した時点で在席していた参加者。
-- 再編成・セット追加で「開始済みセットを全部休んだ在席者」(出場0回のまま数える)と
-- 「途中参加者」(在席していなかったセットの分を補って数える)を見分けるのに使う。
-- 参加者は試合表から外れても記録は残してよいので room_participants への外部キーは張らない。
create table set_attendances (
    match_schedule_id uuid not null references match_schedules (id) on delete cascade,
    set_number        int  not null,
    participant_id    uuid not null,
    primary key (match_schedule_id, set_number, participant_id)
);
