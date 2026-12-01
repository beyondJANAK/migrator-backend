package com.migrator.app.service.profile;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.profile.SourceJoinReq;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.req.profile.TableMappingReq;
import com.migrator.app.dto.res.profile.SourceJoinRes;
import com.migrator.app.entity.profile.ProfileSourceJoin;
import com.migrator.app.enums.profile.SourceJoinType;
import com.migrator.app.repo.profile.ProfileSourceJoinRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static com.migrator.app.core.utils.common.CollectionUtils.orEmpty;
import static com.migrator.app.core.utils.common.StringUtils.blankToNull;
import static com.migrator.app.core.utils.common.StringUtils.splitCsv;

@Service
@RequiredArgsConstructor
public class SourceJoinService {

    private final NullAwareBeanUtils nullAwareBeanUtils;
    private final TypeCompatibility typeCompatibility;

    /**
     * A mapping composing its row from this many tables is a view, and belongs in the source
     * database as one - where it can be indexed, explained and tested.
     */
    private static final int MAX_JOINS = 5;

    private final ProfileSourceJoinRepository sourceJoinRepository;

    public void assertJoinsValid(TableMappingReq row) {
        assertJoinsValid(row, table -> List.of());
    }

    /**
     * @param columnsOf the source table's columns, or an empty list where they could not be read.
     *                  An unreachable source database must not stop somebody editing a profile, so
     *                  an empty list skips the checks that need a schema and leaves the rest.
     */
    public void assertJoinsValid(TableMappingReq row,
                                 Function<String, List<SchemaColumnRes>> columnsOf) {
        List<SourceJoinReq> joins = orEmpty(row.getSourceJoins());
        if (joins.isEmpty()) {
            return;
        }
        if (joins.size() > MAX_JOINS) {
            throw new BadRequestException("A mapping may join at most " + MAX_JOINS
                    + " extra source tables. " + row.getSourceTable()
                    + " would be better served by a view in the source database.");
        }

        Set<String> aliases = new HashSet<>();
        aliases.add(row.getSourceTable().trim().toLowerCase());
        for (SourceJoinReq join : joins) {
            String alias = join.getAlias().trim();
            if (alias.contains(".")) {
                throw new BadRequestException("The alias " + alias
                        + " cannot contain a dot - it is the part in front of one.");
            }
            if (!aliases.add(alias.toLowerCase())) {
                throw new BadRequestException("Two sources on " + row.getSourceTable()
                        + " are both called " + alias + ", so a column named after it is ambiguous.");
            }
            assertJoinOnValid(join, row.getSourceTable());
            assertJoinable(join, row.getSourceTable(), columnsOf);
        }
    }

    /**
     * Whether the two tables can actually be joined on the columns named.
     *
     * <p>The structural check above only proves the pairs are shaped like columns. This one asks
     * the source database whether they exist and whether they can be compared - an integer matched
     * to a varchar is not a slow join, it is a read that fails outright, and finding that out at
     * the first batch of a migration is far too late.</p>
     */
    private void assertJoinable(SourceJoinReq join, String baseTable,
                                Function<String, List<SchemaColumnRes>> columnsOf) {
        List<SchemaColumnRes> baseColumns = columnsOf.apply(baseTable);
        List<SchemaColumnRes> joinColumns = columnsOf.apply(join.getJoinTable().trim());
        if (baseColumns.isEmpty() || joinColumns.isEmpty()) {
            return;
        }

        for (String pair : splitCsv(join.getJoinOn())) {
            String[] sides = pair.split("=");
            String baseName = sides[0].trim();
            String joinName = sides[1].trim();

            SchemaColumnRes base = find(baseColumns, baseName);
            if (base == null) {
                throw new BadRequestException(baseTable + " has no column called " + baseName + ".");
            }
            SchemaColumnRes joined = find(joinColumns, joinName);
            if (joined == null) {
                throw new BadRequestException(join.getJoinTable() + " has no column called "
                        + joinName + ".");
            }
            if (!typeCompatibility.isComparable(base.getDataType(), joined.getDataType())) {
                throw new BadRequestException(baseTable + "." + baseName + " is "
                        + base.getDataType() + " and " + join.getJoinTable() + "." + joinName
                        + " is " + joined.getDataType()
                        + ". These cannot be compared, so the join would fail the whole read.");
            }
        }
    }

    private SchemaColumnRes find(List<SchemaColumnRes> columns, String name) {
        return columns.stream()
                .filter(column -> column.getColumnName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    /** Replaces one table mapping's joins with what was submitted. */
    public void replaceJoins(Long profileId, Long tableMappingId, TableMappingReq row) {
        sourceJoinRepository.deleteAllByTableMapping(tableMappingId);

        List<ProfileSourceJoin> joins = new ArrayList<>();
        int order = 0;
        for (SourceJoinReq join : orEmpty(row.getSourceJoins())) {
            joins.add(ProfileSourceJoin.builder()
                    .tableMappingId(tableMappingId)
                    .profileId(profileId)
                    .joinType(SourceJoinType.valueOf(join.getJoinType()))
                    .joinSchema(blankToNull(join.getJoinSchema()))
                    .joinTable(join.getJoinTable().trim())
                    .alias(join.getAlias().trim())
                    .joinOn(normaliseJoinOn(join.getJoinOn()))
                    // The list's own order is the join order; a number the client also had to keep
                    // straight could only disagree with it.
                    .executionOrder(order++)
                    .build());
        }
        sourceJoinRepository.saveAll(joins);
    }

    /**
     * Copies a profile's joins onto a duplicate of it. {@code tableIdByOriginal} re-points them,
     * because the copied table mappings are new rows: a join left pointing at the original would
     * mean editing one profile changed the other.
     */
    public void copyForProfile(Long sourceProfileId, Long targetProfileId,
                               Map<Long, Long> tableIdByOriginal) {
        List<ProfileSourceJoin> copies = new ArrayList<>();
        for (ProfileSourceJoin join : sourceJoinRepository.findByProfile(sourceProfileId)) {
            Long target = tableIdByOriginal.get(join.getTableMappingId());
            if (target == null) {
                continue;
            }
            ProfileSourceJoin mappedProfileSourceJoin = nullAwareBeanUtils.copyForInsert(join, ProfileSourceJoin::new, "tableMappingId", "profileId");
            mappedProfileSourceJoin.setTableMappingId(target);
            mappedProfileSourceJoin.setProfileId(targetProfileId);
            copies.add(mappedProfileSourceJoin);
        }
        sourceJoinRepository.saveAll(copies);
    }

    public void deleteForTableMapping(Long tableMappingId) {
        sourceJoinRepository.deleteAllByTableMapping(tableMappingId);
    }

    public void deleteForProfile(Long profileId) {
        sourceJoinRepository.deleteAllByProfile(profileId);
    }

    /** Every join for a profile, indexed by table mapping - one query for the whole list. */
    public Map<Long, List<SourceJoinRes>> loadForProfile(Long profileId) {
        Map<Long, List<SourceJoinRes>> byMapping = new HashMap<>();
        for (ProfileSourceJoin join : sourceJoinRepository.findByProfile(profileId)) {
            byMapping.computeIfAbsent(join.getTableMappingId(), key -> new ArrayList<>())
                    .add(nullAwareBeanUtils.copy(join, SourceJoinRes::new));
        }
        return byMapping;
    }

    /** The aliases one mapping's columns may qualify themselves with, its own source table included. */
    public Set<String> aliasesOf(String sourceTable, List<SourceJoinRes> joins) {
        Set<String> aliases = new HashSet<>();
        aliases.add(sourceTable.trim().toLowerCase());
        for (SourceJoinRes join : orEmpty(joins)) {
            aliases.add(join.getAlias().toLowerCase());
        }
        return aliases;
    }

    private void assertJoinOnValid(SourceJoinReq join, String baseTable) {
        List<String> pairs = splitCsv(join.getJoinOn());
        if (pairs.isEmpty()) {
            throw new BadRequestException("The join to " + join.getJoinTable()
                    + " needs the columns that match it to " + baseTable + ".");
        }
        for (String pair : pairs) {
            String[] sides = pair.split("=");
            if (sides.length != 2 || sides[0].isBlank() || sides[1].isBlank()) {
                throw new BadRequestException("The join to " + join.getJoinTable()
                        + " has \"" + pair + "\", which is not a pair of columns."
                        + " Write each one as base_column = joined_column.");
            }
            assertPlainIdentifier(sides[0].trim(), join.getJoinTable());
            assertPlainIdentifier(sides[1].trim(), join.getJoinTable());
        }
    }

    /**
     * A column name and nothing else. The engine builds the join clause from these, so anything
     * that is not an identifier has no reading here that is not an attempt at something else.
     */
    private void assertPlainIdentifier(String value, String joinTable) {
        if (!value.matches("[A-Za-z_][A-Za-z0-9_$]*")) {
            throw new BadRequestException("\"" + value + "\" in the join to " + joinTable
                    + " is not a column name.");
        }
    }

    /** Stored with one spacing so two identical conditions do not read as different ones. */
    private String normaliseJoinOn(String joinOn) {
        List<String> pairs = new ArrayList<>();
        for (String pair : splitCsv(joinOn)) {
            String[] sides = pair.split("=");
            pairs.add(sides[0].trim() + " = " + sides[1].trim());
        }
        return String.join(", ", pairs);
    }

}
