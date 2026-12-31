// Preview renderer: draws ONLY what the exported projection says.
//
// Hard rule (openspec add-danmaku-preview-site, requirement 1): nothing in this file may decide
// motion, visibility or damage. No card names, no pattern names, no path maths. Every position,
// alpha, brightness, size and beam length comes from the baked data.
import * as THREE from './vendor/three.module.js';
import { StaticProjectionSource, LiveProjectionSource, liveCounts } from './projection-source.js';
export { liveCounts } from './projection-source.js';

const ASSET_ROOT = '/src/main/resources/assets';
const DEG = Math.PI / 180;

export function assetUrl(id) {
  const i = id.indexOf(':');
  return `${ASSET_ROOT}/${id.slice(0, i)}/${id.slice(i + 1)}`;
}

/** Triangle soup with per-vertex RGBA, rebuilt every frame like the Minecraft immediate renderer. */
class Batch {
  constructor(scene, texture, blending, triangles) {
    this.geometry = new THREE.BufferGeometry();
    this.allocate(triangles);
    this.material = new THREE.MeshBasicMaterial({
      map: texture, transparent: true, vertexColors: true, depthWrite: false,
      side: THREE.DoubleSide, blending, toneMapped: false,
    });
    this.pickMaterial = new THREE.ShaderMaterial({
      uniforms: { map: { value: texture } }, side: THREE.DoubleSide, depthWrite: true, blending: THREE.NoBlending,
      vertexShader: `attribute vec3 pickColor; attribute vec4 color;
        varying vec3 vPick; varying vec2 vUv; varying float vAlpha; varying float vEnergy;
        void main() { vPick=pickColor; vUv=uv; vAlpha=color.a; vEnergy=max(color.r,max(color.g,color.b));
          gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.0); }`,
      fragmentShader: `uniform sampler2D map; varying vec3 vPick; varying vec2 vUv; varying float vAlpha; varying float vEnergy;
        void main() { vec4 t=texture2D(map,vUv); if(t.a*vAlpha<=0.01 || max(t.r,max(t.g,t.b))*vEnergy<=1.0/255.0) discard;
          gl_FragColor=vec4(vPick,1.0); }`,
    });
    this.mesh = new THREE.Mesh(this.geometry, this.material);
    this.mesh.frustumCulled = false;
    this.n = 0;
    this.bad = 0;
    this.grows = 0;
    scene.add(this.mesh);
  }

  /** (Re)allocate the vertex buffers, preserving whatever is already in them. */
  allocate(triangles) {
    const maxVerts = Math.max(3, Math.ceil(triangles) * 3);
    if (maxVerts <= this.maxVerts) return;
    const position = new Float32Array(maxVerts * 3);
    const uv = new Float32Array(maxVerts * 2);
    const color = new Float32Array(maxVerts * 4);
    const pick = new Float32Array(maxVerts * 3);
    if (this.position) {
      position.set(this.position.subarray(0, this.maxVerts * 3));
      uv.set(this.uv.subarray(0, this.maxVerts * 2));
      color.set(this.color.subarray(0, this.maxVerts * 4));
      pick.set(this.pick.subarray(0, this.maxVerts * 3));
    }
    this.maxVerts = maxVerts;
    this.position = position;
    this.uv = uv;
    this.color = color;
    this.pick = pick;
    this.posAttr = new THREE.BufferAttribute(position, 3).setUsage(THREE.DynamicDrawUsage);
    this.uvAttr = new THREE.BufferAttribute(uv, 2).setUsage(THREE.DynamicDrawUsage);
    this.colorAttr = new THREE.BufferAttribute(color, 4).setUsage(THREE.DynamicDrawUsage);
    this.pickAttr = new THREE.BufferAttribute(pick, 3).setUsage(THREE.DynamicDrawUsage);
    this.geometry.setAttribute('position', this.posAttr);
    this.geometry.setAttribute('uv', this.uvAttr);
    this.geometry.setAttribute('color', this.colorAttr);
    this.geometry.setAttribute('pickColor', this.pickAttr);
    this.geometry.setDrawRange(0, 0);
  }

  begin() { this.n = 0; this.bad = 0; }

  vert(x, y, z, u, v, r, g, b, a) {
    if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z)) { this.bad++; return; }
    // Grow instead of dropping: a dropped vertex is a bullet that silently stops existing.
    if (this.n >= this.maxVerts) { this.allocate(Math.ceil(this.maxVerts / 3 * 1.5)); this.grows++; }
    const p = this.n * 3;
    const q = this.n * 2;
    const c = this.n * 4;
    this.position[p] = x; this.position[p + 1] = y; this.position[p + 2] = z;
    this.uv[q] = u; this.uv[q + 1] = v;
    this.color[c] = r; this.color[c + 1] = g; this.color[c + 2] = b; this.color[c + 3] = a;
    const id = this.pickId || 0;
    this.pick[p] = (id & 255) / 255; this.pick[p + 1] = ((id >> 8) & 255) / 255; this.pick[p + 2] = ((id >> 16) & 255) / 255;
    this.n++;
  }

  end() {
    this.posAttr.needsUpdate = true;
    this.uvAttr.needsUpdate = true;
    this.colorAttr.needsUpdate = true;
    this.pickAttr.needsUpdate = true;
    this.geometry.setDrawRange(0, this.n);
  }
}

export class PreviewRenderer {
  constructor(canvas) {
    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
    this.renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.setClearColor(0x0b0d16, 1);
    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(70, 1, 0.05, 500);
    this.batches = new Map();
    this.textures = new Map();
    this.textureLoads = [];
    this.grid = null;
    this.markers = new THREE.Group();
    this.scene.add(this.markers);
    this.right = new THREE.Vector3();
    this.up = new THREE.Vector3();
    this.forward = new THREE.Vector3();
    this.card = null;
    this.drawn = 0;
    this.bad = 0;
    this.grows = 0;
    this.lastTick = 0;
    this.pickId = 0;
    this.primitives = [];
    this.solids = new THREE.Group();
    this.diagnostics = new THREE.Group();
    this.scene.add(this.solids, this.diagnostics);
  }

  texture(id, repeat) {
    const key = id + (repeat ? '|r' : '');
    let texture = this.textures.get(key);
    if (texture) return texture;
    this.textureLoads.push(new Promise((resolve, reject) => {
      texture = new THREE.TextureLoader().load(assetUrl(id), resolve, undefined,
        () => reject(new Error(`TEXTURE_UNAVAILABLE: ${id}`)));
    }));
    // Observe failures immediately, while retaining the rejection for the capture barrier.
    this.textureLoads.at(-1).catch(() => {});
    texture.colorSpace = THREE.SRGBColorSpace;
    if (repeat) texture.wrapS = texture.wrapT = THREE.RepeatWrapping;
    this.textures.set(key, texture);
    return texture;
  }

  batch(id, additive, triangles) {
    const key = id + '|' + (additive ? 'add' : 'blend');
    let batch = this.batches.get(key);
    if (!batch) {
      batch = new Batch(this.scene, this.texture(id), additive ? THREE.AdditiveBlending : THREE.NormalBlending, triangles);
      this.batches.set(key, batch);
    }
    batch.pickId = this.pickId;
    return batch;
  }

  resize(w, h) {
    this.renderer.setSize(w, h, false);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
  }

  setCard(card) {
    this.card = card;
    this.source = new StaticProjectionSource(card);
    this.clearGroup(this.solids); this.clearGroup(this.diagnostics); this.liveSceneKey=null;
    this.markers.visible=true;
    // Size the bullet buffer from the real peak, not the average: the average under-allocates
    // exactly on the dense cards, and an under-sized buffer silently drops bullets.
    const peak = card.live ? card.members.length : liveCounts(card).reduce((a, b) => (b > a ? b : a), 0);
    const quads = Math.max(1024, Math.ceil(peak * 1.3));
    for (const batch of this.batches.values()) {
      this.scene.remove(batch.mesh);
      batch.geometry.dispose();
      batch.material.dispose();
      batch.pickMaterial.dispose();
    }
    this.batches.clear();
    this.bulletCapacity = quads * 2;
    this.batch(card.renderer.bullet, false, this.bulletCapacity);

    if (this.grid) { this.scene.remove(this.grid); this.grid.geometry.dispose(); this.grid.material.dispose(); }
    const ground = card.scene.groundTop;
    this.grid = new THREE.GridHelper(80, 80, 0x2a3350, 0x161c2c);
    this.grid.position.y = ground;
    this.scene.add(this.grid);

    this.markers.clear();
    const boss = card.scene.boss;
    const bossMarker = new THREE.Mesh(
      new THREE.OctahedronGeometry(0.6, 0),
      new THREE.MeshBasicMaterial({ color: 0xff86c8, wireframe: true }),
    );
    bossMarker.position.set(boss[0], boss[1], boss[2]);
    this.markers.add(bossMarker);

    const stub = card.scene.stub;
    const post = new THREE.Mesh(
      new THREE.BoxGeometry(0.6, 1.8, 0.6),
      new THREE.MeshBasicMaterial({ color: 0x6ad3ff, transparent: true, opacity: 0.22 }),
    );
    post.position.set(stub[0], stub[1] + 0.9, stub[2]);
    this.markers.add(post);
    const ring = new THREE.Mesh(
      new THREE.RingGeometry(0.75, 0.9, 40),
      new THREE.MeshBasicMaterial({ color: 0x6ad3ff, transparent: true, opacity: 0.5, side: THREE.DoubleSide }),
    );
    ring.rotation.x = -Math.PI / 2;
    ring.position.set(stub[0], ground + 0.02, stub[2]);
    this.markers.add(ring);

    for (const warning of card.warnings) {
      if (!warning.laser) continue;
      this.batch(card.renderer.laser, true, 2048);
      break;
    }
  }

  setLive(packet) {
    const source = new LiveProjectionSource(packet);
    if (!this.card?.live) this.setCard(source.card);
    this.card = source.card;
    this.source = source;
    this.markers.visible = false;
    if (!this.liveSceneKey || this.liveSceneKey !== JSON.stringify(packet.scene.obstacles) + packet.scene.groundTop) {
      this.clearGroup(this.solids);
      const ground = new THREE.Mesh(new THREE.PlaneGeometry(200000, 200000), new THREE.MeshBasicMaterial({ color: 0x101624, side: THREE.DoubleSide }));
      ground.rotation.x = -Math.PI / 2; ground.position.y = packet.scene.groundTop - 0.01;
      this.solids.add(ground);
      for (const b of packet.scene.obstacles) {
        const mesh = new THREE.Mesh(new THREE.BoxGeometry(b.maxX-b.minX, b.maxY-b.minY, b.maxZ-b.minZ), new THREE.MeshBasicMaterial({ color: 0x48516b }));
        mesh.position.set((b.minX+b.maxX)/2, (b.minY+b.maxY)/2, (b.minZ+b.maxZ)/2);
        this.solids.add(mesh);
      }
      this.liveSceneKey = JSON.stringify(packet.scene.obstacles) + packet.scene.groundTop;
    }
  }

  clearGroup(group) {
    for (const child of [...group.children]) { group.remove(child); child.geometry?.dispose(); child.material?.dispose(); }
  }

  diagnosticBox(box,color) {
    const helper=new THREE.Box3Helper(new THREE.Box3(new THREE.Vector3(box.minX,box.minY,box.minZ),new THREE.Vector3(box.maxX,box.maxY,box.maxZ)),color);
    this.diagnostics.add(helper);
  }

  diagnosticSphere(point,radius,color) {
    if(radius<=0)return;
    const sphere=new THREE.Mesh(new THREE.SphereGeometry(radius,12,8),new THREE.MeshBasicMaterial({color,wireframe:true}));
    sphere.position.set(point.x,point.y,point.z);this.diagnostics.add(sphere);
  }

  setDiagnostics(box, collision = {members:[],contacts:[]}) {
    this.clearGroup(this.diagnostics);
    if (!box) return;
    if (collision.members.length>4096 || collision.contacts.length>4096) throw new Error('DIAGNOSTIC_OVERLAY_BUDGET');
    this.diagnosticBox(box,0x6ad3ff);
    for (const m of collision.members) {
      if (m.radius<=0) continue;
      const color=m.damaging ? 0xff687a : 0x8a87aa;
      const origin=new THREE.Vector3(m.position.x,m.position.y,m.position.z);
      const sphere=new THREE.Mesh(new THREE.SphereGeometry(m.radius,8,6),new THREE.MeshBasicMaterial({color,wireframe:true}));
      sphere.position.copy(origin);this.diagnostics.add(sphere);
      if (m.laser && m.beamLength>0) {
        const dir=new THREE.Vector3(m.direction.x,m.direction.y,m.direction.z).normalize();
        const beam=new THREE.Mesh(new THREE.CylinderGeometry(m.radius,m.radius,m.beamLength,8,1,true),new THREE.MeshBasicMaterial({color,wireframe:true}));
        beam.position.copy(origin).addScaledVector(dir,m.beamLength/2);beam.quaternion.setFromUnitVectors(new THREE.Vector3(0,1,0),dir);
        this.diagnostics.add(beam);
      }
    }
    for (const c of collision.contacts) {
      if(c.segments.length>8)throw new Error('DIAGNOSTIC_SWEEP_BUDGET');
      this.diagnosticBox(c.targetBox,0x6ad3ff);
      if(c.profile==='LASER') {
        // Production laser narrow phase clips the center ray against this radius-inflated AABB.
        const b=c.targetBox,r=c.radius;
        this.diagnosticBox({minX:b.minX-r,minY:b.minY-r,minZ:b.minZ-r,maxX:b.maxX+r,maxY:b.maxY+r,maxZ:b.maxZ+r},0xff687a);
      }
      for (const s of c.segments) {
        const from=new THREE.Vector3(s.from.x,s.from.y,s.from.z),until=new THREE.Vector3(s.until.x,s.until.y,s.until.z);
        const geometry=new THREE.BufferGeometry().setFromPoints([from,until]);
        this.diagnostics.add(new THREE.Line(geometry,new THREE.LineBasicMaterial({color:0xffd36a})));
        if(c.profile!=='LASER') {
          this.diagnosticSphere(s.from,c.radius,0xff687a);this.diagnosticSphere(s.until,c.radius,0xff687a);
          const length=from.distanceTo(until);
          if(length>0 && c.radius>0) {
            const tube=new THREE.Mesh(new THREE.CylinderGeometry(c.radius,c.radius,length,12,1,true),new THREE.MeshBasicMaterial({color:0xff687a,wireframe:true}));
            tube.position.copy(from).add(until).multiplyScalar(.5);
            tube.quaternion.setFromUnitVectors(new THREE.Vector3(0,1,0),until.clone().sub(from).normalize());this.diagnostics.add(tube);
          }
        }
      }
      this.diagnosticSphere(c.point,.04,0xffffff);
    }
  }

  pick(primitive) {
    this.primitives.push(primitive);
    this.pickId = this.primitives.length;
  }

  /** Camera basis in world space (billboards are drawn like the Minecraft renderer draws them). */
  updateBasis() {
    this.camera.updateMatrixWorld();
    this.right.setFromMatrixColumn(this.camera.matrixWorld, 0).normalize();
    this.up.setFromMatrixColumn(this.camera.matrixWorld, 1).normalize();
    this.forward.setFromMatrixColumn(this.camera.matrixWorld, 2).normalize().negate();
  }

  quad(batch, x, y, z, half, r, g, b, a, angle, uvScale, tag) {
    if (!Number.isFinite(x) || !Number.isFinite(y) || !Number.isFinite(z) || !Number.isFinite(half) || !Number.isFinite(angle === undefined ? 0 : angle)) {
      this.badLabel = 'quad:' + (tag || '?') + ':' + [x, y, z, half, angle].join(',');
      return;
    }
    const right = this.right;
    const up = this.up;
    let rx = right.x, ry = right.y, rz = right.z;
    let ux = up.x, uy = up.y, uz = up.z;
    if (angle) {
      const c = Math.cos(angle);
      const s = Math.sin(angle);
      const nrx = rx * c + ux * s, nry = ry * c + uy * s, nrz = rz * c + uz * s;
      const nux = -rx * s + ux * c, nuy = -ry * s + uy * c, nuz = -rz * s + uz * c;
      rx = nrx; ry = nry; rz = nrz; ux = nux; uy = nuy; uz = nuz;
    }
    const ax = rx * half, ay = ry * half, az = rz * half;
    const bx = ux * half, by = uy * half, bz = uz * half;
    const v = uvScale || 1;
    batch.vert(x - ax - bx, y - ay - by, z - az - bz, 0, v, r, g, b, a);
    batch.vert(x + ax - bx, y + ay - by, z + az - bz, 1, v, r, g, b, a);
    batch.vert(x + ax + bx, y + ay + by, z + az + bz, 1, 0, r, g, b, a);
    batch.vert(x - ax - bx, y - ay - by, z - az - bz, 0, v, r, g, b, a);
    batch.vert(x + ax + bx, y + ay + by, z + az + bz, 1, 0, r, g, b, a);
    batch.vert(x - ax + bx, y - ay + by, z - az + bz, 0, 0, r, g, b, a);
  }

  star(card, styleIndex, x, y, z, half, angle, r, g, b, a) {
    if (!Number.isFinite(half) || !Number.isFinite(angle)) { this.badLabel = 'star'; return; }
    const style = card.styles[styleIndex];
    const outline = style.outline;
    const batch = this.batch(style.texture, false, this.bulletCapacity);
    const cos = Math.cos(angle);
    const sin = Math.sin(angle);
    const right = this.right;
    const up = this.up;
    const forward = this.forward;
    const h = half * (style.half || 0.25);
    // Local (lx, ly, lz) in the camera-facing frame, tumbled around local X like the game does.
    const put = (lx, ly, lz, u, v) => {
      const ty = ly * cos - lz * sin;
      const tz = ly * sin + lz * cos;
      batch.vert(
        x + right.x * lx + up.x * ty + forward.x * tz,
        y + right.y * lx + up.y * ty + forward.y * tz,
        z + right.z * lx + up.z * ty + forward.z * tz,
        u, v, r, g, b, a,
      );
    };
    const P = [];
    for (let i = 0; i < 10; i++) P.push([outline[i][0] * half, outline[i][1] * half]);
    for (let i = 0; i < 10; i++) {
      const j = (i + 1) % 10;
      const [px, py] = P[i];
      const [qx, qy] = P[j];
      put(0, 0, h, 0.5, 0.5); put(px, py, h, 0, 0); put(qx, qy, h, 1, 0);
      put(qx, qy, h, 1, 0); put(0, 0, -h, 0.5, 0.5); put(qx, qy, -h, 1, 0);
      put(px, py, -h, 0, 0); put(px, py, h, 0, 1); put(qx, qy, h, 1, 1);
      put(qx, qy, -h, 1, 0); put(px, py, -h, 0, 0); put(px, py, h, 0, 1);
    }
  }

  render(tick) {
    const card = this.card;
    if (!card) return;
    this.updateBasis();
    for (const batch of this.batches.values()) batch.begin();
    this.drawn = 0;
    this.primitives = [];
    this.pickId = 0;
    this.lastTick = tick;

    for (const member of card.members) {
      const s = this.source.sample(member, tick);
      if (!s) continue;
      const style = card.styles[member.style];
      const tint = style._color || (style._color = new THREE.Color(style.tint));
      const alpha = s[4];
      if (alpha <= 0.002) continue;
      this.drawn++;
      const brightness = s[5];
      const r = tint.r * brightness;
      const g = tint.g * brightness;
      const b = tint.b * brightness;
      const x = s[1], y = s[2], z = s[3];
      const age = this.source.age(member, tick);
      this.pick({ token: member.token || '', kind: member.laser ? 'beam' : 'body', position: [x,y,z],
        alpha, brightness, visualHalf: style.radius * style.scale * s[6],
        ...(member.laser ? { direction: [s[8],s[9],s[10]], beamLength: s[7] } : {}) });

      if (member.laser) {
        this.renderLaser(card, member, style, x, y, z, s, age, alpha, r, g, b);
        continue;
      }
      const size = s[6];
      const half = style.radius * style.scale * size;
      if (half <= 0) continue;
      if (style.mesh === 'star') {
        const tumble = style.tumbleAmp > 0 && style.tumblePeriod > 0
          ? style.tumbleAmp * Math.sin(2 * Math.PI * age / style.tumblePeriod) * DEG
          : 0;
        this.star(card, member.style, x, y, z, half, tumble, r, g, b, alpha);
      } else {
        this.quad(this.batch(style.texture, false, this.bulletCapacity), x, y, z, half, r, g, b, alpha, 0, 1, 'bullet');
      }
    }

    this.renderWarnings(card, tick);
    this.pickId = 0;
    this.renderBillboards(card, tick);
    this.renderGuides(card, tick);

    for (const batch of this.batches.values()) batch.end();
    this.bad = 0;
    this.grows = 0;
    for (const batch of this.batches.values()) {
      this.bad += batch.bad;
      this.grows += batch.grows;
    }
    this.renderer.render(this.scene, this.camera);
  }

  renderLaser(card, member, style, x, y, z, s, age, alpha, r, g, b) {
    const length = s[7];
    const envelope = Math.max(0, Math.min(1, Math.min(age / 3, (member.life - age) / 3)));
    if (envelope <= 0) return;
    const radius = style.radius * s[6] * envelope;
    if (radius <= 0) return;
    const dir = [s[8], s[9], s[10]];
    const h = Math.hypot(dir[0], dir[2]);
    const rx = h < 1e-6 ? 1 : dir[2] / h;
    const rz = h < 1e-6 ? 0 : -dir[0] / h;

    const circle = this.batch(card.renderer.circle, true, 2048);
    this.quad(circle, x, y, z, radius * 2.2, 1 - r, 1 - g, 1 - b,
      200 / 255 * envelope * alpha, age * 1.4 * DEG, 1, 'ring');

    if (length >= 0.001) {
      const beam = this.batch(card.renderer.laser, true, 4096);
      this.ribbon(beam, x, y, z, dir, rx, rz, length, radius * 1.9, r, g, b, 70 / 255 * envelope * alpha);
      this.ribbon(beam, x, y, z, dir, rx, rz, length, radius, r, g, b, 235 / 255 * envelope * alpha);
      this.ribbon(beam, x, y, z, dir, rx, rz, length, radius * 0.45,
        0.25 * r + 0.75, 0.25 * g + 0.75, 0.25 * b + 0.75, envelope * alpha);
    }

    const cap = this.batch(card.renderer.cap, true, 2048);
    const cr = 0.25 * r + 0.75, cg = 0.25 * g + 0.75, cb = 0.25 * b + 0.75;
    const capAlpha = 235 / 255 * envelope * alpha;
    this.quad(cap, x, y, z, radius, cr, cg, cb, capAlpha, 0, 1, 'cap0');
    if (length >= 0.001) {
      this.quad(cap, x + dir[0] * length, y + dir[1] * length, z + dir[2] * length,
        radius, cr, cg, cb, capAlpha, 0, 1, 'cap1');
    }
  }

  ribbon(batch, x, y, z, dir, rx, rz, length, width, r, g, b, a) {
    if (!Number.isFinite(length) || !Number.isFinite(width) || !Number.isFinite(rx) || !Number.isFinite(rz)) {
      this.badLabel = 'ribbon';
      return;
    }
    const ax = rx * width, az = rz * width;
    const tx = x + dir[0] * length, ty = y + dir[1] * length, tz = z + dir[2] * length;
    // uv v repeats along the beam exactly like the game's emitBeam.
    batch.vert(x - ax, y, z - az, 0, 0, r, g, b, a);
    batch.vert(x + ax, y, z + az, 1, 0, r, g, b, a);
    batch.vert(tx + ax, ty, tz + az, 1, length, r, g, b, a);
    batch.vert(x - ax, y, z - az, 0, 0, r, g, b, a);
    batch.vert(tx + ax, ty, tz + az, 1, length, r, g, b, a);
    batch.vert(tx - ax, ty, tz - az, 0, length, r, g, b, a);
  }

  renderWarnings(card, tick) {
    for (const warning of card.warnings) {
      if (tick < warning.from || tick >= warning.until) continue;
      const src = warning.src;
      const dir = warning.dir;
      const styleRadius = card.styles[warning.style].radius;
      this.pick({ token: '', kind: warning.laser ? 'beam-warning' : 'warning', position: [...src],
        alpha: (warning.laser ? 100 : 170) / 255, brightness: 1, visualHalf: warning.laser ? styleRadius * 0.22 : 0.08,
        ...(warning.laser ? { direction: [...dir], beamLength: warning.beam } : {}) });
      if (warning.laser) {
        const h = Math.hypot(dir[0], dir[2]);
        const rx = h < 1e-6 ? 1 : dir[2] / h;
        const rz = h < 1e-6 ? 0 : -dir[0] / h;
        this.ribbon(this.batch(card.renderer.laser, true, 4096), src[0], src[1], src[2], dir, rx, rz,
          warning.beam, styleRadius * 0.22, 1, 0, 0, 100 / 255);
        const circle = this.batch(card.renderer.circle, true, 2048);
        this.quad(circle, src[0], src[1], src[2], styleRadius * 2.2, 1, 0, 0, 140 / 255, tick * 1.4 * DEG, 1, 'warnRing');
      } else {
        const batch = this.batch(card.renderer.warning, true, 2048);
        this.quad(batch, src[0], src[1], src[2], 0.08, 1, 0.25, 0.25, 170 / 255, 0, 1, 'warnDot');
      }
    }
  }

  renderBillboards(card, tick) {
    for (const billboard of card.billboards) {
      if (Math.abs(billboard.t - tick) > 0.75) continue;
      const tint = new THREE.Color(billboard.tint);
      const batch = this.batch(billboard.texture, true, 2048);
      this.quad(batch, billboard.pos[0], billboard.pos[1], billboard.pos[2],
        billboard.size / 2, tint.r, tint.g, tint.b, 200 / 255, billboard.angle, 1, 'billboard');
    }
  }

  renderGuides(card, tick) {
    for (const guide of card.guides) {
      if (Math.abs(guide.t - tick) > 0.75) continue;
      const batch = this.batch(card.renderer.bullet, false, 4096);
      for (const point of guide.p) {
        this.quad(batch, point[0], point[1], point[2], 0.035, 80 / 255, 160 / 255, 255 / 255, 100 / 255, 0, 1, 'guide');
      }
    }
  }

  /** Captures the explicit boundary without rAF. GPU ID/depth pass conservatively selects nearest fragments. */
  async captureFrame(hud, assist = false) {
    await Promise.all(this.textureLoads);
    if (this.renderer.getContext().isContextLost()) throw new Error('WEBGL_CONTEXT_LOST');
    const width = this.renderer.domElement.width, height = this.renderer.domElement.height;
    if (!width || !height || width > 3840 || height > 2160) throw new Error('VIEWPORT_BUDGET');
    const target = new THREE.WebGLRenderTarget(width, height, { depthBuffer: true });
    target.texture.colorSpace = THREE.SRGBColorSpace;
    const pickTarget = assist ? new THREE.WebGLRenderTarget(width,height,{depthBuffer:true}) : null;
    const pixels = new Uint8Array(width * height * 4);
    const oldTarget = this.renderer.getRenderTarget();
    const oldColor = this.renderer.getClearColor(new THREE.Color()), oldAlpha = this.renderer.getClearAlpha();
    const visible = new Map();
    const hidden = [this.grid, this.markers, this.diagnostics].filter(Boolean).map(o => [o,o.visible]);
    const solidMaterials = [];
    try {
      this.renderer.setRenderTarget(target);
      this.renderer.render(this.scene, this.camera);
      this.renderer.readRenderTargetPixels(target, 0, 0, width, height, pixels);
      const output = document.createElement('canvas'); output.width = width; output.height = height;
      const ctx = output.getContext('2d');
      const flipped = new Uint8ClampedArray(pixels.length);
      for (let y = 0; y < height; y++) flipped.set(pixels.subarray(y*width*4,(y+1)*width*4), (height-y-1)*width*4);
      ctx.putImageData(new ImageData(flipped,width,height),0,0);
      ctx.fillStyle = 'rgba(8,12,22,.88)'; ctx.fillRect(12,12,Math.min(width-24,780),hud.length*23+16);
      ctx.font = '15px monospace'; ctx.fillStyle = '#e8ecff';
      hud.forEach((line,i) => ctx.fillText(line,22,37+i*23));
      if (assist) {
        hidden.forEach(([o]) => { o.visible = false; });
        for (const batch of this.batches.values()) batch.mesh.material = batch.pickMaterial;
        this.solids.traverse(o => { if (o.isMesh) { solidMaterials.push([o,o.material]); o.material = new THREE.MeshBasicMaterial({color:0,side:THREE.DoubleSide}); } });
        this.renderer.setClearColor(0,1);
        this.renderer.setRenderTarget(pickTarget);
        this.renderer.clear(); this.renderer.render(this.scene,this.camera);
        this.renderer.readRenderTargetPixels(pickTarget,0,0,width,height,pixels);
        // HUD pixels hide underlying geometry in both the captured image and the assist surface.
        for (let y=0; y<height; y++) for (let x=0; x<width; x++) {
          if (x>=12 && x<Math.min(width-12,792) && height-y-1>=12 && height-y-1<hud.length*23+28) continue;
          const i=(y*width+x)*4, id=pixels[i]+(pixels[i+1]<<8)+(pixels[i+2]<<16);
          if (!id || id>this.primitives.length) continue;
          const b=visible.get(id) || {pixels:0,minX:x,maxX:x,minY:height-y-1,maxY:height-y-1};
          b.pixels++; b.minX=Math.min(b.minX,x); b.maxX=Math.max(b.maxX,x);
          b.minY=Math.min(b.minY,height-y-1); b.maxY=Math.max(b.maxY,height-y-1); visible.set(id,b);
        }
      }
      return { png: output.toDataURL('image/png'), width, height,
        primitives: [...visible].map(([id,screen]) => ({...this.primitives[id-1],screen})),
        visibility: 'GPU_NEAREST_FRAGMENT_PROXY_V1',
        limitations: ['conservative-transparent-overlap','alpha-threshold-0.01','color-threshold-1/255','no-boss-model-occlusion','sampled-frames-only'] };
    } finally {
      for (const batch of this.batches.values()) batch.mesh.material = batch.material;
      for (const [o,material] of solidMaterials) { o.material.dispose(); o.material=material; }
      hidden.forEach(([o,v]) => { o.visible=v; });
      this.renderer.setClearColor(oldColor,oldAlpha); this.renderer.setRenderTarget(oldTarget); target.dispose(); pickTarget?.dispose();
    }
  }
}
