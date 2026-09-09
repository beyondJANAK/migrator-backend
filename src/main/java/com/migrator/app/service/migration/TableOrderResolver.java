package com.migrator.app.service.migration;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class TableOrderResolver {

    /**
     * The result of ordering. {@code order} is empty when {@code cycles} is not: there is no
     * partial answer worth acting on, and returning one invites acting on it.
     */
    public record Ordering(List<String> order, List<List<String>> cycles) {

        public boolean hasCycle() {
            return !cycles.isEmpty();
        }
    }

    /**
     * @param dependencies each table, mapped to the tables that must be written before it. Tables
     *                     outside the key set are ignored - a profile that does not write a parent
     *                     is a separate finding, not an ordering problem.
     * @param preferred    the profile's own order, used to break ties so the result is stable and
     *                     recognisable rather than whatever the hash iteration produced.
     */
    public Ordering resolve(Map<String, Set<String>> dependencies, List<String> preferred) {
        Map<String, Set<String>> graph = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : dependencies.entrySet()) {
            Set<String> parents = new LinkedHashSet<>();
            for (String parent : entry.getValue()) {
                // A self-reference is a cycle of one and is caught below; a parent nobody writes
                // cannot constrain an order among the tables that are written.
                if (dependencies.containsKey(parent)) {
                    parents.add(parent);
                }
            }
            graph.put(entry.getKey(), parents);
        }

        List<String> order = new ArrayList<>();
        Set<String> done = new LinkedHashSet<>();
        // Kahn's algorithm walked in the profile's own order rather than by node degree: among
        // tables that are equally ready, the one the user put first is the one that goes first.
        List<String> queue = new ArrayList<>(preferred.stream().filter(graph::containsKey).toList());
        graph.keySet().stream().filter(table -> !queue.contains(table)).forEach(queue::add);

        boolean progressed = true;
        while (progressed && done.size() < graph.size()) {
            progressed = false;
            for (String table : queue) {
                if (done.contains(table)) {
                    continue;
                }
                if (done.containsAll(graph.get(table))) {
                    order.add(table);
                    done.add(table);
                    progressed = true;
                }
            }
        }

        if (done.size() == graph.size()) {
            return new Ordering(order, List.of());
        }

        // Whatever is left is in a cycle or downstream of one. Only the cycles themselves are
        // reported: a table blocked by a cycle is fixed by fixing the cycle, and listing it too
        // would bury the finding that matters under its consequences.
        Map<String, Set<String>> remaining = new HashMap<>();
        graph.forEach((table, parents) -> {
            if (!done.contains(table)) {
                Set<String> unresolved = new LinkedHashSet<>(parents);
                unresolved.removeAll(done);
                remaining.put(table, unresolved);
            }
        });
        return new Ordering(List.of(), findCycles(remaining));
    }

    private List<List<String>> findCycles(Map<String, Set<String>> graph) {
        Tarjan tarjan = new Tarjan(graph);
        graph.keySet().forEach(tarjan::visit);
        return tarjan.cycles;
    }

    private static final class Tarjan {

        private final Map<String, Set<String>> graph;
        private final Map<String, Integer> index = new HashMap<>();
        private final Map<String, Integer> lowLink = new HashMap<>();
        private final Deque<String> stack = new ArrayDeque<>();
        private final Set<String> onStack = new LinkedHashSet<>();
        private final List<List<String>> cycles = new ArrayList<>();
        private int nextIndex;

        private Tarjan(Map<String, Set<String>> graph) {
            this.graph = graph;
        }

        private void visit(String start) {
            if (index.containsKey(start)) {
                return;
            }
            // Each frame remembers how far through its parents it had got, which is what replaces
            // the recursive call returning.
            Deque<Frame> frames = new ArrayDeque<>();
            frames.push(open(start));

            while (!frames.isEmpty()) {
                Frame frame = frames.peek();
                if (frame.parents.hasNext()) {
                    String parent = frame.parents.next();
                    if (!graph.containsKey(parent)) {
                        continue;
                    }
                    if (!index.containsKey(parent)) {
                        frame.pending = parent;
                        frames.push(open(parent));
                    } else if (onStack.contains(parent)) {
                        lowLink.merge(frame.table, index.get(parent), Math::min);
                    }
                    continue;
                }

                frames.pop();
                closeComponent(frame.table);
                Frame caller = frames.peek();
                if (caller != null && caller.pending != null) {
                    lowLink.merge(caller.table, lowLink.get(caller.pending), Math::min);
                    caller.pending = null;
                }
            }
        }

        private Frame open(String table) {
            index.put(table, nextIndex);
            lowLink.put(table, nextIndex);
            nextIndex++;
            stack.push(table);
            onStack.add(table);
            return new Frame(table, graph.getOrDefault(table, Set.of()).iterator());
        }

        /** A root of a component pops it; anything with more than one member is a cycle. */
        private void closeComponent(String table) {
            if (!lowLink.get(table).equals(index.get(table))) {
                return;
            }
            List<String> component = new ArrayList<>();
            String member;
            do {
                member = stack.pop();
                onStack.remove(member);
                component.add(member);
            } while (!member.equals(table));

            boolean selfReferencing = graph.getOrDefault(table, Set.of()).contains(table);
            if (component.size() > 1 || selfReferencing) {
                // Reversed so the component reads in the order it was walked rather than the order
                // it was popped, which is the order someone would trace it by hand.
                Collections.reverse(component);
                cycles.add(List.copyOf(component));
            }
        }

        private static final class Frame {
            private final String table;
            private final Iterator<String> parents;
            /** The child currently being descended into, so its low link can be folded back in. */
            private String pending;

            private Frame(String table, Iterator<String> parents) {
                this.table = table;
                this.parents = parents;
            }
        }
    }
}
