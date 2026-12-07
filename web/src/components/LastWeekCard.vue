<script setup lang="ts">
// Home's "Last week" card: from Monday until last week's report is opened (Status.report.unseen), its
// daily screen time against the week before, and the way to the report. It folds in once the days
// are read (they're local, but reading them from Android takes a moment).
import { computed, onMounted } from 'vue';
import Icon from '@beedywool/kit/components/Icon.vue';
import Collapse from '@beedywool/kit/components/Collapse.vue';
import ReportHeadline from '@/components/report/ReportHeadline.vue';
import { state } from '@/lib/state';
import { loadReport, report } from '@/lib/reportStore';
import { duration, isoWeek, mondayOfWeek, weekLabel, weekReport } from '@/lib/report';

const unseen = computed(() => state.status?.report.unseen ?? '');
const monday = computed(() => (unseen.value ? mondayOfWeek(unseen.value) : null));
onMounted(() => {
    if (unseen.value) void loadReport();
});
const week = computed(() => (report.data && monday.value ? weekReport(report.data.days, monday.value) : null));
const top = computed(() => week.value?.apps[0]);
const label = (pkg: string) => report.data?.labels[pkg] ?? pkg;
</script>

<template>
    <Collapse>
        <section v-if="monday && week && week.avg != null" class="card stack">
            <div class="card-head">
                <Icon name="report" />
                <h2>Last week</h2>
                <span class="chip">W{{ isoWeek(monday).week }}</span>
            </div>
            <ReportHeadline
                :value="duration(week.avg)"
                unit="a day"
                :delta="week.prevAvg == null ? null : week.avg - week.prevAvg"
                vs="the week before"
                per=" a day"
            />
            <div class="setting end">
                <div class="grow">
                    <div>{{ weekLabel(monday) }}</div>
                    <div v-if="top" class="muted small ellipsis">
                        Most used: {{ label(top.pkg) }}, {{ duration(top.ms) }}
                    </div>
                </div>
                <RouterLink :to="`/report?week=${unseen}`" class="btn btn-filled st">See report</RouterLink>
            </div>
        </section>
    </Collapse>
</template>

<!-- The kit's settings rows, as its own cards use them (a line between rows, none under the head) -->
<style scoped src="@beedywool/kit/components/settingRows.css"></style>
