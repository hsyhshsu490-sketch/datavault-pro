import { Response } from 'express';

class RealtimeHub {
  private readonly adminClients = new Set<Response>();
  private readonly userClients = new Map<string, Set<Response>>();
  private heartbeatTimer: NodeJS.Timeout | null = null;

  constructor() {
    this.heartbeatTimer = setInterval(() => {
      for (const res of this.adminClients) {
        this.writeEvent(res, 'ping', { ts: Date.now() });
      }
      for (const clients of this.userClients.values()) {
        for (const res of clients) {
          this.writeEvent(res, 'ping', { ts: Date.now() });
        }
      }
    }, 25000);
    this.heartbeatTimer.unref();
  }

  subscribeAdmin(res: Response): void {
    this.initSseHeaders(res);
    this.adminClients.add(res);
    this.writeEvent(res, 'connected', { channel: 'admin', ts: Date.now() });

    res.on('close', () => {
      this.adminClients.delete(res);
    });
  }

  subscribeUser(userId: string, res: Response): void {
    this.initSseHeaders(res);
    let set = this.userClients.get(userId);
    if (!set) {
      set = new Set();
      this.userClients.set(userId, set);
    }
    set.add(res);
    this.writeEvent(res, 'connected', { channel: 'user', userId, ts: Date.now() });

    res.on('close', () => {
      const current = this.userClients.get(userId);
      if (current) {
        current.delete(res);
        if (current.size === 0) {
          this.userClients.delete(userId);
        }
      }
    });
  }

  broadcastAdmin(event: string, payload: unknown): void {
    for (const res of this.adminClients) {
      this.writeEvent(res, event, payload);
    }
  }

  broadcastUser(userId: string, event: string, payload: unknown): void {
    const clients = this.userClients.get(userId);
    if (!clients) return;
    for (const res of clients) {
      this.writeEvent(res, event, payload);
    }
  }

  broadcastAllUsers(event: string, payload: unknown): void {
    for (const clients of this.userClients.values()) {
      for (const res of clients) {
        this.writeEvent(res, event, payload);
      }
    }
  }

  closeAll(): void {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
    for (const res of this.adminClients) {
      res.end();
    }
    this.adminClients.clear();
    for (const clients of this.userClients.values()) {
      for (const res of clients) {
        res.end();
      }
    }
    this.userClients.clear();
  }

  private initSseHeaders(res: Response): void {
    res.setHeader('Content-Type', 'text/event-stream');
    res.setHeader('Cache-Control', 'no-cache, no-transform');
    res.setHeader('Connection', 'keep-alive');
    res.setHeader('X-Accel-Buffering', 'no');
    res.flushHeaders?.();
  }

  private writeEvent(res: Response, event: string, data: unknown): void {
    try {
      res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
    } catch {
      // Closed connection cleaned up via close listener
    }
  }
}

export const realtimeHub = new RealtimeHub();
