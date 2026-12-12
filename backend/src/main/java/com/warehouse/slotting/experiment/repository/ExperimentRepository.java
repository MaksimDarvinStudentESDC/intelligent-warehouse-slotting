package com.warehouse.slotting.experiment.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.warehouse.slotting.experiment.model.*;

import java.util.*;

@Repository
public class ExperimentRepository {
    final JdbcTemplate db;

    public ExperimentRepository(JdbcTemplate db) {
        this.db = db;
    }

    public long create(String name, ExperimentConfig c, String protocol) {
        var ids = new ArrayList<Long>();
        for (String key : List.of("nearest_feasible", "pick_frequency", "weighted_score")) {
            boolean w = key.equals("weighted_score");
            var x = c.weights();
            ids.add(db.queryForObject("insert into strategy_configs(name,strategy_code,w_class,w_distance,w_shelf_life,w_density,low_shelf_life_days,top_n,frozen_at) values (?,?::strategy_code,?,?,?,?,?,?,now()) returning id", Long.class, UUID.randomUUID().toString(), key, w ? x.classWeight() : null, w ? x.distanceWeight() : null, w ? x.expiryWeight() : null, w ? x.utilizationWeight() : null, w ? c.shortShelfLifeDays() : null, c.topN()));
        }
        return db.queryForObject("insert into experiments(name,low_shelf_life_days,protocol,b1_config_id,b2_config_id,optimized_config_id) values (?,?,?::jsonb,?,?,?) returning id", Long.class, name, c.shortShelfLifeDays(), protocol, ids.get(0), ids.get(1), ids.get(2));
    }

    public void lock(long id) {
        db.update("update experiments set locked_at=now() where id=? and locked_at is null", id);
    }

    public Map<String, Object> get(long id) {
        return db.queryForMap("select id,name,protocol::text,locked_at,outcome_level::text from experiments where id=?", id);
    }

    public List<Map<String, Object>> list() {
        return db.queryForList("select id,name,created_at,locked_at,outcome_level::text from experiments order by id desc");
    }

    public long config(long id, String key) {
        String col = switch (key) {
            case "nearest_feasible" -> "b1_config_id";
            case "pick_frequency" -> "b2_config_id";
            case "weighted_score" -> "optimized_config_id";
            default -> throw new IllegalArgumentException();
        };
        return db.queryForObject("select " + col + " from experiments where id=?", Long.class, id);
    }

    public void outcome(long id, String outcome) {
        db.update("update experiments set outcome_level=?::outcome_level where id=? and locked_at is not null", outcome, id);
    }
}