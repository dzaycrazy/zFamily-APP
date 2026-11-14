/**
 * call.ts — bộ máy gọi thoại/video 1-1 (WebRTC) của app zFamily.
 * Chạy trong WebView của CallActivity.java (chỉ tải asset nội bộ). Mọi cuộc gọi mạng đi qua ZfNative.api (Java, HTTPS).
 *
 * Giao thức khớp Server/Call/call.js + public/call.js của zfamily-v49_92:
 *   caller: nhận SSE `call_accepted` → tạo offer → POST /api/call/signal {signal:{type:"offer", payload}}
 *   callee: nhận signal offer → answer → POST signal {type:"answer", payload}
 *   2 bên trao {type:"candidate", payload: RTCIceCandidateInit}
 *   kết thúc: POST /api/call/end {callId} · máy chủ báo `call_ended` cho cả hai
 *   giữ cuộc gọi sống: POST /api/call/ping {callId} định kỳ (pingEveryMs từ /api/call/ice)
 */

interface CallArgs {
  role: "caller" | "callee";
  callId: string;
  video: boolean;
  peer: string;
  convId: string;
}

interface ApiReply {
  status: number;
  json: any;
}

interface ZfNativeApi {
  args(): CallArgs;
  api(method: string, path: string, body?: unknown): Promise<ApiReply>;
  onEvent(fn: (ev: any) => void): void;
  onHangup(fn: () => void): void;
  speaker(on: boolean): void;
  finish(): void;
}

declare const ZfNative: ZfNativeApi;

type Status = "connecting" | "ringing" | "active" | "reconnecting" | "ended";

class CallEngine {
  private readonly a: CallArgs;
  private pc: RTCPeerConnection | null = null;
  private local: MediaStream | null = null;
  private pendingCandidates: RTCIceCandidateInit[] = [];
  private status: Status = "connecting";
  private activeSince = 0;
  private timer: number | undefined;
  private pingTimer: number | undefined;
  private ending = false;
  private offered = false;
  private micOn = true;
  private camOn: boolean;
  private speakerOn: boolean;
  /** xử lý sự kiện lần lượt (offer có thể đến trước khi PC dựng xong) */
  private chain: Promise<void> = Promise.resolve();
  private ready: Promise<void>;

  constructor(args: CallArgs) {
    this.a = args;
    this.camOn = args.video;
    this.speakerOn = args.video;
    document.body.classList.toggle("video-call", args.video);
    this.el("peer").textContent = args.peer || "";
    this.el("avatar").textContent = (args.peer || "z").trim().charAt(0).toUpperCase() || "z";
    if (!args.video) this.el("bCam").classList.add("hidden");
    this.bindButtons();
    this.setStatus(args.role === "caller" ? "ringing" : "connecting");
    this.ready = this.setup();
    ZfNative.onEvent((ev) => {
      this.chain = this.chain.then(() => this.ready).then(() => this.onEvent(ev)).catch((e) => console.error("[call] event", e));
    });
    ZfNative.onHangup(() => { void this.hangup(); });
  }

  // ── giao diện ──
  private el(id: string): HTMLElement {
    return document.getElementById(id) as HTMLElement;
  }

  private bindButtons(): void {
    this.el("bEnd").onclick = () => { void this.hangup(); };
    this.el("bMic").onclick = () => {
      this.micOn = !this.micOn;
      this.local?.getAudioTracks().forEach((t) => (t.enabled = this.micOn));
      this.el("bMic").classList.toggle("off", !this.micOn);
      this.el("bMic").textContent = this.micOn ? "Mic" : "Mic tắt";
    };
    this.el("bCam").onclick = () => {
      this.camOn = !this.camOn;
      this.local?.getVideoTracks().forEach((t) => (t.enabled = this.camOn));
      this.el("bCam").classList.toggle("off", !this.camOn);
      this.el("bCam").textContent = this.camOn ? "Camera" : "Cam tắt";
    };
    this.el("bSpk").onclick = () => {
      this.speakerOn = !this.speakerOn;
      ZfNative.speaker(this.speakerOn);
      this.el("bSpk").classList.toggle("off", this.speakerOn);
    };
    this.el("bSpk").classList.toggle("off", this.speakerOn);
  }

  private setStatus(s: Status): void {
    this.status = s;
    const text: Record<Status, string> = {
      connecting: "Đang kết nối…",
      ringing: "Đang đổ chuông…",
      active: "00:00",
      reconnecting: "Đang kết nối lại…",
      ended: "Cuộc gọi đã kết thúc",
    };
    this.el("status").textContent = text[s];
  }

  private startTimer(): void {
    if (this.timer !== undefined) return;
    this.activeSince = Date.now();
    this.timer = window.setInterval(() => {
      if (this.status !== "active") return;
      const sec = Math.floor((Date.now() - this.activeSince) / 1000);
      const m = Math.floor(sec / 60);
      const s = sec % 60;
      this.el("status").textContent = (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
    }, 500);
  }

  // ── dựng kết nối ──
  private async setup(): Promise<void> {
    let iceServers: RTCIceServer[] = [{ urls: "stun:stun.l.google.com:19302" }];
    let pingEvery = 15000;
    const ice = await ZfNative.api("GET", "/api/call/ice");
    if (ice.json && Array.isArray(ice.json.iceServers)) iceServers = ice.json.iceServers;
    if (ice.json && typeof ice.json.pingEveryMs === "number") pingEvery = ice.json.pingEveryMs;

    try {
      this.local = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
        video: this.a.video ? { facingMode: "user", width: { ideal: 640 }, height: { ideal: 480 } } : false,
      });
    } catch (e) {
      this.setStatus("ended");
      this.el("status").textContent = "Không mở được micro/camera";
      await this.hangup();
      return;
    }
    if (this.a.video) (this.el("local") as HTMLVideoElement).srcObject = this.local;

    const pc = new RTCPeerConnection({ iceServers });
    this.pc = pc;
    this.local.getTracks().forEach((t) => pc.addTrack(t, this.local as MediaStream));
    pc.onicecandidate = (e) => {
      if (e.candidate) void this.signal({ type: "candidate", payload: e.candidate.toJSON() });
    };
    pc.ontrack = (e) => {
      const remote = this.el("remote") as HTMLVideoElement;
      if (remote.srcObject !== e.streams[0]) remote.srcObject = e.streams[0];
      if (this.a.video) document.body.classList.add("has-video");
    };
    pc.onconnectionstatechange = () => {
      const s = pc.connectionState;
      if (s === "connected") this.becameActive();
      else if (s === "disconnected") this.setStatus("reconnecting");
      else if (s === "failed") {
        this.setStatus("ended");
        this.el("status").textContent = "Mất kết nối";
        void this.hangup();
      }
    };
    this.pingTimer = window.setInterval(() => {
      void ZfNative.api("POST", "/api/call/ping", { callId: this.a.callId }).then((r) => {
        if (r.json && r.json.alive === false) this.finish("Cuộc gọi đã kết thúc");
      });
    }, pingEvery);
  }

  private becameActive(): void {
    if (this.status === "active") return;
    this.setStatus("active");
    this.startTimer();
    if (this.a.video) document.body.classList.add("has-video");
  }

  private signal(signal: { type: string; payload: unknown }): Promise<ApiReply> {
    return ZfNative.api("POST", "/api/call/signal", { callId: this.a.callId, signal });
  }

  // ── sự kiện từ máy chủ ──
  private async onEvent(ev: any): Promise<void> {
    if (!ev || (ev.callId && ev.callId !== this.a.callId)) return;
    switch (ev.type) {
      case "call_accepted":
        if (this.a.role === "caller") await this.makeOffer();
        break;
      case "call_signal":
        await this.onSignal(ev.signal);
        break;
      case "call_ended":
        this.finish(this.reasonText(ev.reason));
        break;
      case "call_peer_suspended":
        this.setStatus("reconnecting");
        break;
      case "call_peer_resumed":
        if (this.status === "reconnecting") this.setStatus("active");
        break;
      default:
        break;
    }
  }

  private reasonText(r: string | undefined): string {
    switch (r) {
      case "declined": return "Người kia đã từ chối";
      case "busy": return "Người kia đang bận";
      case "no_answer": return "Không ai trả lời";
      case "cancelled": return "Cuộc gọi đã bị huỷ";
      default: return "Cuộc gọi đã kết thúc";
    }
  }

  private async makeOffer(): Promise<void> {
    if (!this.pc || this.offered) return;
    this.offered = true;
    const offer = await this.pc.createOffer();
    await this.pc.setLocalDescription(offer);
    await this.signal({ type: "offer", payload: offer });
  }

  private async flushCandidates(): Promise<void> {
    const list = this.pendingCandidates.splice(0);
    for (const c of list) {
      try { await this.pc?.addIceCandidate(new RTCIceCandidate(c)); } catch (_) { /* bỏ ứng viên hỏng */ }
    }
  }

  private async onSignal(sig: any): Promise<void> {
    const pc = this.pc;
    if (!pc || !sig) return;
    if (sig.type === "offer") {
      await pc.setRemoteDescription(new RTCSessionDescription(sig.payload));
      await this.flushCandidates();
      const answer = await pc.createAnswer();
      await pc.setLocalDescription(answer);
      await this.signal({ type: "answer", payload: answer });
    } else if (sig.type === "answer") {
      await pc.setRemoteDescription(new RTCSessionDescription(sig.payload));
      await this.flushCandidates();
    } else if (sig.type === "candidate") {
      if (pc.remoteDescription && pc.remoteDescription.type) {
        try { await pc.addIceCandidate(new RTCIceCandidate(sig.payload)); } catch (_) { /* bỏ */ }
      } else {
        this.pendingCandidates.push(sig.payload);
      }
    }
  }

  // ── kết thúc ──
  /** Người dùng bấm kết thúc: báo máy chủ rồi đóng */
  async hangup(): Promise<void> {
    if (this.ending) return;
    this.ending = true;
    try {
      await ZfNative.api("POST", "/api/call/end", { callId: this.a.callId });
    } catch (_) { /* đóng dù sao */ }
    this.cleanup();
    ZfNative.finish();
  }

  /** Máy chủ báo kết thúc: hiện lý do ~1,2 giây rồi đóng */
  private finish(text: string): void {
    if (this.ending) return;
    this.ending = true;
    this.setStatus("ended");
    this.el("status").textContent = text;
    this.cleanup();
    window.setTimeout(() => ZfNative.finish(), 1200);
  }

  private cleanup(): void {
    if (this.timer !== undefined) window.clearInterval(this.timer);
    if (this.pingTimer !== undefined) window.clearInterval(this.pingTimer);
    this.timer = undefined;
    this.pingTimer = undefined;
    this.local?.getTracks().forEach((t) => t.stop());
    this.pc?.close();
    this.pc = null;
  }
}

// Khởi động: native.js đã dựng ZfNative
(function boot(): void {
  const args = ZfNative.args();
  if (!args || !args.callId) {
    ZfNative.finish();
    return;
  }
  new CallEngine(args);
})();
