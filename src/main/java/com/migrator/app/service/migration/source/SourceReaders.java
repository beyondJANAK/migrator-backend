package com.migrator.app.service.migration.source;

import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.enums.profile.SourceKind;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The one place that turns a source kind into a reader (platform review §8).
 *
 * <p>Its whole purpose is to be the <em>only</em> such place. §8's rule is that the engine contains
 * no branch on source kind; that is only enforceable if there is a single point where the choice is
 * made, and everything after it holds a {@link SourceReader} it cannot interrogate. A second
 * {@code switch} on {@link SourceKind} anywhere in {@code service/migration} is the smell that the
 * seam has started leaking.</p>
 *
 * <p>Built from every {@code SourceReader} bean Spring finds, so adding CSV or a second SQL dialect
 * is a new class and nothing else - no registration list to remember to update, which is the usual
 * way a registry like this goes stale.</p>
 */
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
