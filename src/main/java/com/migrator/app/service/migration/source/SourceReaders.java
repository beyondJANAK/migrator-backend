package com.migrator.app.service.migration.source;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.enums.profile.SourceKind;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class SourceReaders {

    private final Map<SourceKind, SourceReader> byKind = new EnumMap<>(SourceKind.class);

    public SourceReaders(List<SourceReader> readers) {
        for (SourceReader reader : readers) {
            SourceReader existing = byKind.put(reader.kind(), reader);
            if (existing != null) {
                // Two readers claiming one kind means one of them is silently never used, and which
                // one wins depends on bean ordering. Better to refuse to start.
                throw new IllegalStateException("Two source readers claim " + reader.kind() + ": "
                        + existing.getClass().getSimpleName() + " and "
                        + reader.getClass().getSimpleName());
            }
        }
    }

    public SourceReader forKind(SourceKind kind) {
        SourceReader reader = byKind.get(kind);
        if (reader == null) {
            throw new BadRequestException("No reader is available for a "
                    + kind.getLabel().toLowerCase() + " source.");
        }
        return reader;
    }

    public SourceReader forSource(SourceHandle source) {
        return forKind(source.kind());
    }
}
