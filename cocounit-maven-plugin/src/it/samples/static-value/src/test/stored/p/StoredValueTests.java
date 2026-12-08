package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class MapStore {
    static final Map<Integer, Integer> VALUES = new HashMap<Integer, Integer>();
}

class ArrayStore {
    static final int[] VALUES = new int[1];
}

class ListStore {
    static final List<Integer> VALUES = new ArrayList<Integer>();
}

class AtomicStore {
    static final AtomicInteger VALUE = new AtomicInteger();
}

class FieldStore {
    static int plain;
}

class WideStore {
    static long wide;
}

class Box {
    int value;
}

class Table {
    static final int[] CODES = { 7 };
}

class BTest {
    @Test
    void test() throws Exception {
        // First: D is not yet in the segment when computeIfAbsent starts.
        storeInMap();
        storeInArray();
        storeInList();
        storeInAtomic();
        storeThroughField();
        storeThroughFields();
        storeInBox();
        readTable();
    }

    private static void storeInMap() {
        MapStore.VALUES.computeIfAbsent(0, k -> D.v());
    }

    private static void storeInArray() {
        ArrayStore.VALUES[0] = D.v();
    }

    private static void storeInList() {
        ListStore.VALUES.add(D.v());
    }

    private static void storeInAtomic() {
        AtomicStore.VALUE.set(D.v());
    }

    private static void storeThroughField() throws Exception {
        FieldStore.class.getDeclaredField("plain").setInt(null, D.v());
    }

    private static void storeThroughFields() throws Exception {
        for (Field field : WideStore.class.getDeclaredFields()) {
            if (field.getName().equals("wide")) {
                field.setLong(null, D.v());
            }
        }
    }

    private static void storeInBox() throws Exception {
        Box box = new Box();
        Box.class.getDeclaredField("value").setInt(box, D.v());
        assertEquals(D.v(), box.value);
    }

    private static void readTable() {
        assertEquals(7, Table.CODES[0]);
    }
}

class CArrayTest {
    @Test
    void test() {
        assertEquals(1, ArrayStore.VALUES[0]);
    }
}

class CListTest {
    @Test
    void test() {
        assertEquals(1, ListStore.VALUES.get(0).intValue());
    }
}

class CAtomicTest {
    @Test
    void test() {
        assertEquals(1, AtomicStore.VALUE.get());
    }
}

class CFieldTest {
    @Test
    void test() {
        assertEquals(1, FieldStore.plain);
    }
}

class CMapTest {
    @Test
    void test() {
        assertEquals(1, MapStore.VALUES.get(0).intValue());
    }
}

class CWideTest {
    @Test
    void test() {
        assertEquals(1L, WideStore.wide);
    }
}

class UnrelatedTest {
    @Test
    void test() {
        Box box = new Box();
        box.value = 7;
        assertEquals(Table.CODES[0], box.value);
    }
}
