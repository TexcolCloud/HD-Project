package cn.dormlink.dispatch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

class RoutePlannerTest {
    final Instant now = Instant.parse("2026-11-07T00:00:00Z");

    @Test
    void urgentJobGoesToTheWorkerWhoCanArriveSooner() {
        var busy =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of("current"));
        var free =
                new RoutePlanner.Worker(
                        "2",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 4),
                        List.of());
        var locked = job("current", "A", 1, "1", true, "1", 0);
        var urgent = urgentJob("urgent", null);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(busy, free),
                                        List.of(locked, urgent),
                                        Map.of(),
                                        2,
                                        1));

        assertThat(result.unassigned()).isEmpty();
        assertThat(result.routes().getFirst().stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("current");
        assertThat(result.routes().get(1).stops())
                .singleElement()
                .satisfies(
                        stop -> {
                            assertThat(stop.orderId()).isEqualTo("urgent");
                            assertThat(stop.etaStart()).isEqualTo(now.plusSeconds(7 * 60));
                        });
    }

    @Test
    void twoUrgentJobsPrecedeOrdinaryWorkWithoutAnAppointmentGap() {
        var stops = planUrgentPair(null);
        assertThat(stops.subList(0, 2))
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactlyInAnyOrder("first", "second");
        assertThat(stops.getLast().orderId()).isEqualTo("normal");
    }

    @Test
    void ordinaryWorkCanFillTheGapAfterAnEarlierUrgentJob() {
        Instant appointment = now.plusSeconds(30 * 60);
        var stops = planUrgentPair(appointment);
        assertThat(stops)
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("first", "normal", "second");
        assertThat(stops.getLast().etaStart()).isEqualTo(appointment);
    }

    private List<RoutePlanner.Stop> planUrgentPair(Instant appointment) {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var normal = job("normal", "A", 1, null, false, "1", 0);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(
                                                normal,
                                                urgentJob("first", null),
                                                urgentJob("second", appointment)),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.unassigned()).isEmpty();
        return result.routes().getFirst().stops();
    }

    private RoutePlanner.Job urgentJob(String id, Instant appointment) {
        return new RoutePlanner.Job(
                id,
                new RoutePlanner.Node("A", 1),
                "URGENT",
                now,
                10,
                appointment,
                appointment == null ? null : appointment.plusSeconds(3600),
                appointment != null,
                null,
                false,
                null,
                -1);
    }

    @Test
    void personalEntranceCalibrationChangesOnlyThatWorkersTravelEstimate() {
        var location = new RoutePlanner.Node("A", 1);
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A", "B"),
                        true,
                        now.plusSeconds(7200),
                        location,
                        List.of(),
                        Map.of("A:B", 6));
        var ordinary =
                new RoutePlanner.Worker(
                        "2", Set.of("A", "B"), true, now.plusSeconds(7200), location, List.of());
        var job =
                new RoutePlanner.Job(
                        "one",
                        new RoutePlanner.Node("B", 1),
                        "NORMAL",
                        now,
                        10,
                        null,
                        null,
                        false,
                        "1",
                        false,
                        null,
                        -1);
        var input =
                new RoutePlanner.Snapshot(
                        now, List.of(worker, ordinary), List.of(job), Map.of("A:B", 8), 2, 1);
        var result = new RoutePlanner().plan(input);
        assertThat(
                        result.routes().stream()
                                .filter(route -> route.managerId().equals("1"))
                                .findFirst()
                                .orElseThrow()
                                .stops()
                                .getFirst()
                                .travelMinutes())
                .isEqualTo(8);
        var baselineWorker =
                new RoutePlanner.Worker(
                        "1", Set.of("A", "B"), true, now.plusSeconds(7200), location, List.of());
        var baseline =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(baselineWorker),
                                        List.of(job),
                                        Map.of("A:B", 8),
                                        2,
                                        1));
        assertThat(baseline.routes().getFirst().stops().getFirst().travelMinutes()).isEqualTo(10);
    }

    @Test
    void exhaustedSearchReturnsOnlyCurrentlyFeasibleWorkAndExplainsEveryRemainingJob() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var result =
                new RoutePlanner(1)
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(
                                                job(
                                                        "old-unauthorized",
                                                        "B",
                                                        1,
                                                        null,
                                                        false,
                                                        "1",
                                                        0),
                                                job("first", "A", 1, null, false, null, -1),
                                                job("second", "A", 1, null, false, null, -1)),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().getFirst().stops()).isEmpty();
        assertThat(result.unassigned())
                .extracting(RoutePlanner.Unassigned::orderId)
                .containsExactlyInAnyOrder("old-unauthorized", "first", "second");
        assertThat(result.unassigned())
                .filteredOn(u -> !u.orderId().equals("old-unauthorized"))
                .extracting(RoutePlanner.Unassigned::code)
                .containsOnly("BUDGET_EXHAUSTED");
    }

    @Test
    void ordinaryWorkCanFillAnUrgentAppointmentGapWithoutDelayingItsVisit() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(8 * 3600),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        Instant appointment = now.plusSeconds(5 * 3600);
        var urgent =
                new RoutePlanner.Job(
                        "urgent",
                        new RoutePlanner.Node("A", 1),
                        "URGENT",
                        now,
                        10,
                        appointment,
                        appointment.plusSeconds(3600),
                        true,
                        null,
                        false,
                        null,
                        -1);
        var normal = job("normal", "A", 1, null, false, null, -1);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(urgent, normal),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.unassigned()).isEmpty();
        var stops = result.routes().getFirst().stops();
        assertThat(stops)
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("normal", "urgent");
        assertThat(stops.getFirst().etaStart()).isBefore(appointment);
        assertThat(stops.get(1).etaStart()).isEqualTo(appointment);
    }

    @Test
    void aNewlyOnlineManagerCanShareExistingUnclaimedWorkWithoutMovingOwnedTasks() {
        var first =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var newcomer =
                new RoutePlanner.Worker(
                        "2",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(first, newcomer),
                                        List.of(
                                                job("a", "A", 1, null, false, "1", 0),
                                                job("b", "A", 1, null, false, "1", 1),
                                                job("c", "A", 1, null, false, "1", 2)),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().stream().map(r -> r.stops().size()).toList())
                .containsExactly(2, 1);
    }

    @Test
    void insertsNewJobAfterLockedCurrentAndNeverBreaksBuildingScope() {
        var planner = new RoutePlanner();
        var a =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A", "B"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 3),
                        List.of("current"));
        var b =
                new RoutePlanner.Worker(
                        "2",
                        Set.of("B"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("B", 1),
                        List.of());
        var current = job("current", "A", 3, "1", true, "1", 0);
        var previous = job("old", "A", 5, null, false, "1", 1);
        var added = job("new", "A", 4, null, false, null, -1);
        var result =
                planner.plan(
                        new RoutePlanner.Snapshot(
                                now,
                                List.of(a, b),
                                List.of(current, previous, added),
                                Map.of("A:B", 8, "B:A", 8),
                                2,
                                1));
        assertThat(result.unassigned()).isEmpty();
        assertThat(
                        result.routes().stream()
                                .filter(r -> r.managerId().equals("1"))
                                .findFirst()
                                .orElseThrow()
                                .stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("current", "new", "old");
        assertThat(
                        result.routes().stream()
                                .filter(r -> r.managerId().equals("2"))
                                .findFirst()
                                .orElseThrow()
                                .stops())
                .isEmpty();
    }

    RoutePlanner.Job job(
            String id,
            String building,
            int floor,
            String owner,
            boolean locked,
            String previous,
            int position) {
        return new RoutePlanner.Job(
                id,
                new RoutePlanner.Node(building, floor),
                "NORMAL",
                now.minusSeconds(120),
                10,
                null,
                null,
                false,
                owner,
                locked,
                previous,
                position);
    }

    @Test
    void urgentArrivalCanDisplaceAnUnacceptedRecommendationWhenShiftIsFull() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(900),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var old = job("normal", "A", 1, null, false, "1", 0);
        var urgent =
                new RoutePlanner.Job(
                        "urgent",
                        new RoutePlanner.Node("A", 1),
                        "URGENT",
                        now,
                        10,
                        null,
                        null,
                        false,
                        null,
                        false,
                        null,
                        -1);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(old, urgent),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().getFirst().stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("urgent");
        assertThat(result.unassigned())
                .extracting(RoutePlanner.Unassigned::orderId)
                .containsExactly("normal");
    }

    @Test
    void satisfiesConfirmedWindowAndDoesNotClaimSavingsAgainstAnInfeasibleBaseline() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var older = job("older", "A", 1, null, false, null, -1);
        var appointment =
                new RoutePlanner.Job(
                        "appointment",
                        new RoutePlanner.Node("A", 1),
                        "NORMAL",
                        now,
                        10,
                        now,
                        now.plusSeconds(720),
                        true,
                        null,
                        false,
                        null,
                        -1);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(older, appointment),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.unassigned()).isEmpty();
        assertThat(result.routes().getFirst().stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("appointment", "older");
        assertThat(result.metrics().baselineTravelMinutes()).isEqualTo(-1);
    }

    @Test
    void offlineOwnerKeepsCurrentTaskPastShiftEndButReceivesNoNewWork() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        false,
                        now.minusSeconds(60),
                        new RoutePlanner.Node("A", 3),
                        List.of("current"));
        var current = job("current", "A", 3, "1", true, "1", 0);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(current, job("new", "A", 4, null, false, null, -1)),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().getFirst().stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("current");
        assertThat(result.unassigned())
                .extracting(RoutePlanner.Unassigned::code)
                .containsExactly("NO_AVAILABLE_MANAGER");
    }

    @Test
    void usesRemainingDurationToShareWorkAcrossTwoManagers() {
        var first =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var second =
                new RoutePlanner.Worker(
                        "2",
                        Set.of("A"),
                        true,
                        now.plusSeconds(7200),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var longJob =
                new RoutePlanner.Job(
                        "long",
                        new RoutePlanner.Node("A", 1),
                        "NORMAL",
                        now.minusSeconds(600),
                        60,
                        null,
                        null,
                        false,
                        "1",
                        false,
                        "1",
                        0);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(first, second),
                                        List.of(longJob, job("new", "A", 1, null, false, null, -1)),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().get(0).stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("long");
        assertThat(result.routes().get(1).stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("new");
    }

    @Test
    void urgentArrivalCannotEvictAnAlreadyConfirmedAppointment() {
        var worker =
                new RoutePlanner.Worker(
                        "1",
                        Set.of("A"),
                        true,
                        now.plusSeconds(900),
                        new RoutePlanner.Node("A", 1),
                        List.of());
        var confirmed =
                new RoutePlanner.Job(
                        "confirmed",
                        new RoutePlanner.Node("A", 1),
                        "NORMAL",
                        now.minusSeconds(120),
                        10,
                        now,
                        now.plusSeconds(900),
                        true,
                        null,
                        false,
                        "1",
                        0);
        var urgent =
                new RoutePlanner.Job(
                        "urgent",
                        new RoutePlanner.Node("A", 1),
                        "URGENT",
                        now,
                        10,
                        null,
                        null,
                        false,
                        null,
                        false,
                        null,
                        -1);
        var result =
                new RoutePlanner()
                        .plan(
                                new RoutePlanner.Snapshot(
                                        now,
                                        List.of(worker),
                                        List.of(confirmed, urgent),
                                        Map.of(),
                                        2,
                                        1));
        assertThat(result.routes().getFirst().stops())
                .extracting(RoutePlanner.Stop::orderId)
                .containsExactly("confirmed");
        assertThat(result.unassigned())
                .extracting(RoutePlanner.Unassigned::orderId)
                .containsExactly("urgent");
    }
}
