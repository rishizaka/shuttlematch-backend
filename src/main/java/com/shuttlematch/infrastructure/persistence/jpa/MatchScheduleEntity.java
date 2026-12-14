package com.shuttlematch.infrastructure.persistence.jpa;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.FetchType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * match_schedules テーブルに対応する JPA エンティティ(集約ルート相当)。
 */
@Entity
@Table(name = "match_schedules")
@Getter
@Setter
@NoArgsConstructor
public class MatchScheduleEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    // DB の default now() に任せる
    @Column(name = "generated_at", insertable = false, updatable = false)
    private OffsetDateTime generatedAt;

    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("matchNumber ASC")
    private List<MatchEntity> matches = new ArrayList<>();

    /**
     * セットを開始した時点で在席していた参加者(set_attendances)。
     * matches と同じ JOIN で取ると matches(List)が在席の行数ぶん重複するので、別の SELECT で先に読む
     * (open-in-view は無効なので遅延読み込みにはしない)。
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT)
    @CollectionTable(name = "set_attendances", joinColumns = @JoinColumn(name = "match_schedule_id"))
    private Set<SetAttendanceEmbeddable> attendances = new HashSet<>();

    public void addMatch(MatchEntity match) {
        match.setSchedule(this);
        this.matches.add(match);
    }
}
