package net.thevpc.ntexup.test;

import net.thevpc.ntexup.lib.geometry3d.impl.mesh.Csg;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.MeshIO;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.TriMesh;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R3D-04/05/07: solids have the right volume and outward faces, boolean operations add up, files import. */
class TestTriMesh {
    @Test
    void solidsHaveTheirAnalyticVolumeAndOutwardFaces() {
        assertEquals(2 * 3 * 4, TriMesh.box(0, 0, 0, 2, 3, 4).volume(), 1e-9);
        assertEquals(Math.PI * 4 * 10, TriMesh.cylinder(0, 0, 0, 2, 2, 10, 128, true).volume(), Math.PI * 40 * 0.01);
        assertEquals(Math.PI * 9 * 6 / 3, TriMesh.cone(0, 0, 0, 3, 6, 128).volume(), Math.PI * 18 * 0.01);
        assertEquals(2 * Math.PI * Math.PI * 5 * 1, TriMesh.torus(0, 0, 0, 5, 1, 96, 48).volume(), 2 * Math.PI * Math.PI * 5 * 0.02);
        assertEquals(4.0 / 3 * Math.PI * 8, TriMesh.icosphere(0, 0, 0, 2, 3).volume(), 4.0 / 3 * Math.PI * 8 * 0.03);
        double caps = 4.0 / 3 * Math.PI * 1 + Math.PI * 1 * 4;
        assertEquals(caps, TriMesh.capsule(0, 0, 0, 1, 4, 96).volume(), caps * 0.03);
    }

    @Test
    void extrudeTriangulatesAConcavePolygon() {
        // L shape of area 3 (2x2 minus 1x1), depth 2
        double[][] l = {{0, 0}, {2, 0}, {2, 1}, {1, 1}, {1, 2}, {0, 2}};
        assertEquals(6, TriMesh.extrude(l, 0, 2).volume(), 1e-9);
        // the same polygon given clockwise gives the same solid
        double[][] cw = {{0, 2}, {1, 2}, {1, 1}, {2, 1}, {2, 0}, {0, 0}};
        assertEquals(6, TriMesh.extrude(cw, 0, 2).volume(), 1e-9);
    }

    @Test
    void latheRevolvesAProfile() {
        // profile of a cylinder of radius 1 height 2, closed at the axis
        var profile = java.util.List.of(new double[]{0, 0}, new double[]{1, 0}, new double[]{1, 2}, new double[]{0, 2});
        assertEquals(Math.PI * 2, TriMesh.lathe(0, 0, profile, 128).volume(), Math.PI * 2 * 0.01);
    }

    @Test
    void booleanOperationsAddUpOnVolume() {
        TriMesh a = TriMesh.box(0, 0, 0, 2, 2, 2);
        TriMesh b = TriMesh.box(1, 0, 0, 2, 2, 2); // overlaps a by 1 x 2 x 2 = 4
        assertEquals(8 + 8 - 4, Csg.union(a, b).volume(), 1e-6);
        assertEquals(8 - 4, Csg.subtract(a, b).volume(), 1e-6);
        assertEquals(4, Csg.intersect(a, b).volume(), 1e-6);
        // a hole: a cylinder through a box
        TriMesh hole = Csg.subtract(TriMesh.box(0, 0, 0, 4, 4, 4), TriMesh.cylinder(0, 0, 0, 1, 1, 6, 64, true));
        double expected = 64 - Math.PI * 1 * 4;
        assertEquals(expected, hole.volume(), expected * 0.02);
    }

    @Test
    void tagsFollowTheirFaces() {
        TriMesh a = TriMesh.box(0, 0, 0, 2, 2, 2).setTag("a");
        TriMesh b = TriMesh.box(0.5, 0.5, 0.5, 2, 2, 2).setTag("b");
        var u = Csg.union(a, b);
        assertTrue(u.tags.contains("a") && u.tags.contains("b"));
    }

    @Test
    void objAndStlFilesImport() {
        String obj = "# cube corner\nv 0 0 0\nv 1 0 0\nv 0 1 0\nv 0 0 1\nf 1 3 2\nf 1 2 4\nf 1 4 3\nf 2 3 4\n";
        TriMesh t = MeshIO.read(obj.getBytes(StandardCharsets.UTF_8), "t.obj");
        assertEquals(4, t.size());
        assertEquals(1.0 / 6, Math.abs(t.volume()), 1e-9);
        // quad faces are fanned and negative indexes count from the end
        TriMesh q = MeshIO.readObj("v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nf -4 -3 -2 -1\n");
        assertEquals(2, q.size());
        // ascii and binary STL
        String ascii = "solid x\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid x\n";
        assertEquals(1, MeshIO.read(ascii.getBytes(StandardCharsets.US_ASCII), "a.stl").size());
        ByteBuffer bin = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN);
        bin.position(80);
        bin.putInt(1);
        bin.position(84 + 12);
        for (float f : new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}) {
            bin.putFloat(f);
        }
        TriMesh b = MeshIO.read(bin.array(), "b.stl");
        assertEquals(1, b.size());
        assertEquals(1.0, b.tris.get(0)[3], 1e-6);
    }

    @Test
    void fitCentresAndScales() {
        TriMesh m = TriMesh.box(10, 20, 30, 2, 4, 8).fit(4);
        double[] b = m.bounds();
        assertEquals(4, b[5] - b[2], 1e-9);
        assertEquals(0, (b[0] + b[3]) / 2, 1e-9);
        assertEquals(0, (b[1] + b[4]) / 2, 1e-9);
    }
}
