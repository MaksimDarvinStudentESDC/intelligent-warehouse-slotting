package com.warehouse.slotting.experiment.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.warehouse.slotting.experiment.model.*;
import com.warehouse.slotting.experiment.metrics.*;

import java.util.*;

@Repository
public class SimulationRepository {
    final JdbcTemplate db;

    public SimulationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public long queue(ScenarioRepository.Stored s, String version) {
        return db.queryForObject("insert into sim_runs(scenario_id,warehouse_id,sim_code_version) values (?,?,?) returning id", Long.class, s.id(), s.warehouse(), version);
    }

    public void start(long run) {
        db.update("update sim_runs set status='running',started_at=now() where id=?", run);
    }

    public void finish(long run, boolean valid) {
        db.update("update sim_runs set status='completed',is_valid=?,finished_at=now() where id=?", valid, run);
    }

    public void fail(long run, String message) {
        db.update("update sim_runs set status='failed',error_message=?,finished_at=now(),is_valid=false where id=?", message, run);
    }

    public void save(long run, long config, ScenarioRepository.Stored s, SimulationResult r, KpiCalculator.Metrics m) {
        for (var o : r.operations()) {
            String type = switch (o.type()) {
                case PUTAWAY -> "putaway";
                case RELOCATION -> "relocation";
                case REJECTION -> "rejected";
            };
            db.update("insert into sim_operations(run_id,warehouse_id,strategy_config_id,seq_no,operation_type,batch_id,from_location_id,to_location_id,distance_m,checkpoint_no) values (?,?,?,?,?::sim_operation_type,?,?,?,?,?)", run, s.warehouse(), config, o.sequence(), type, s.batches().get(o.batchId()), o.fromLocationId() == null ? null : s.locations().get(o.fromLocationId()), o.toLocationId() == null ? null : s.locations().get(o.toLocationId()), o.type() == SimulationResult.OperationType.PUTAWAY ? o.receivingDistanceM().add(o.destinationDistanceM()) : null, o.checkpointNo());
        }
        metric(run, config, "kpi1_avg_distance", -1, m.kpi1());
        metric(run, config, "kpi2_additional_movements", -1, m.kpi2());
        metric(run, config, "kpi3_utilization", -1, m.kpi3());
        metric(run, config, "kpi4_violations", -1, m.kpi4());
        metric(run, config, "si1_short_life_in_fast_zone", -1, m.si1());
        metric(run, config, "si2_explained_share", -1, m.si2());
        metric(run, config, "rejections", -1, m.rejected());
        metric(run, config, "runtime_ms", -1, m.runtimeMs());
        m.checkpointUtilization().forEach((k, v) -> metric(run, config, "kpi3_utilization", k, v));

    }

    private void metric(long run, long config, String code, int checkpoint, Number value) {
        if (value != null)
            db.update("insert into sim_run_metrics(run_id,strategy_config_id,metric_code,checkpoint_no,value) values (?,?,?::metric_code,?,?)", run, config, code, checkpoint, value);
    }

    public List<Map<String, Object>> status(long id) {
        return db.queryForList("select s.name,s.seed,s.kind::text,r.id,r.status::text,r.is_valid,r.error_message from scenarios s join sim_runs r on r.scenario_id=s.id where s.experiment_id=? order by s.id", id);
    }

    public List<ComparisonService.Observation> results(long id) {
        var rows = db.queryForList("select r.id as run_id,c.id as config_id,c.strategy_code::text as strategy,s.generator_params::text as params,e.low_shelf_life_days as threshold from sim_runs r join scenarios s on s.id=r.scenario_id join experiments e on e.id=s.experiment_id join strategy_configs c on c.id in (e.b1_config_id,e.b2_config_id,e.optimized_config_id) where e.id=? and r.status='completed' order by s.id,c.id", id);
        var out = new ArrayList<ComparisonService.Observation>();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        for (var row : rows) {
            long run = ((Number) row.get("run_id")).longValue(), config = ((Number) row.get("config_id")).longValue();
            ScenarioDefinition def;
            try {
                def = json.treeToValue(json.readTree((String) row.get("params")).get("definition"), ScenarioDefinition.class);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            Map<String, Double> values = new HashMap<>();
            Map<Integer, Double> checkpoints = new TreeMap<>();
            db.query("select metric_code::text,checkpoint_no,value from sim_run_metrics where run_id=? and strategy_config_id=?", rs -> {
                int cp = rs.getInt(2);
                if (cp == -1) values.put(rs.getString(1), rs.getDouble(3));
                else if (rs.getString(1).equals("kpi3_utilization")) checkpoints.put(cp, rs.getDouble(3));
            }, run, config);
            var counts = db.queryForMap("select count(*) filter(where o.operation_type='putaway') as accepted,count(*) filter(where o.operation_type='rejected') as rejected,coalesce(sum(b.volume_dm3) filter(where o.operation_type='rejected'),0) as rejected_volume from sim_operations o join batches b on b.id=o.batch_id where o.run_id=? and o.strategy_config_id=?", run, config);
            // Rebuild final placements from deterministic initial state and persisted operations.
            var snapshot = new com.warehouse.slotting.experiment.generator.SyntheticDataGenerator().generate(def);
            var placed = new HashSet<Long>(snapshot.initialPlacements().keySet());
            db.query("select b.batch_code from sim_operations o join batches b on b.id=o.batch_id where o.run_id=? and o.strategy_config_id=? and o.operation_type='putaway'", rs -> {
                String code = rs.getString(1);
                snapshot.arrivals().stream().filter(b -> b.code().equals(code)).findFirst().ifPresent(b -> placed.add(b.id()));
            }, run, config);
            var date = snapshot.arrivals().isEmpty() ? def.startDate() : snapshot.arrivals().get(snapshot.arrivals().size() - 1).receivingDate();
            long shortCount = java.util.stream.Stream.concat(snapshot.initialStock().stream(), snapshot.arrivals().stream()).filter(b -> placed.contains(b.id()) && b.expiryDate() != null).filter(b -> {
                long days = java.time.temporal.ChronoUnit.DAYS.between(date, b.expiryDate());
                return days >= 0 && days < ((Number) row.get("threshold")).intValue();
            }).count();
            var m = new KpiCalculator.Metrics(values.get("kpi1_avg_distance"), required(values, "kpi2_additional_movements"), values.get("kpi3_utilization"), required(values, "kpi4_violations"), values.get("si1_short_life_in_fast_zone"), values.get("si2_explained_share"), ((Number) counts.get("accepted")).longValue(), ((Number) counts.get("rejected")).longValue(), (java.math.BigDecimal) counts.get("rejected_volume"), shortCount, required(values, "runtime_ms"), checkpoints);
            out.add(new ComparisonService.Observation(def, (String) row.get("strategy"), m));
        }
        return out;
    }

    private long required(Map<String, Double> values, String key) {
        return Objects.requireNonNull(values.get(key), "Missing metric: " + key).longValue();
    }
}