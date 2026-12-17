type Frame = { body: string };
type Subscription = { unsubscribe(): void };

/** Lo que se necesita del cliente STOMP. */
export interface LiveConnection {
  subscribe(destination: string, onFrame: (frame: Frame) => void): Subscription;
}

interface Listener {
  onData(data: unknown, type: string): void;
  onReconnect?(): void;
}

interface Topic {
  listeners: Set<Listener>;
  subscription: Subscription | null;
}

/**
 * Lo que cada pantalla escucha en vivo, por la única conexión de la pestaña, la de {@link useRealtime}
 * (07-api/realtime.md). Se puede escuchar antes de que haya conexión: se suscribe al conectarse y otra vez en cada
 * reconexión. Si varias partes escuchan el mismo destino, comparten la suscripción.
 */
export class LiveTopics {
  private readonly topics = new Map<string, Topic>();
  private connection: LiveConnection | null = null;
  private connectedBefore = false;

  /**
   * @param onReconnect lo que se llama al volver de una caída: lo que se mandó mientras tanto se perdió, y hay que
   * pedirlo por REST
   * @returns cómo dejar de escuchar
   */
  listen<T>(destination: string, onData: (data: T, type: string) => void, onReconnect?: () => void): () => void {
    const listener: Listener = { onData: (data, type) => onData(data as T, type), onReconnect };
    let topic = this.topics.get(destination);
    if (!topic) {
      topic = { listeners: new Set(), subscription: null };
      this.topics.set(destination, topic);
      this.subscribe(destination, topic);
    }
    topic.listeners.add(listener);
    const own = topic;
    return () => {
      if (!own.listeners.delete(listener) || own.listeners.size > 0) return;
      this.topics.delete(destination);
      own.subscription?.unsubscribe();
    };
  }

  /** Si lo que cambie va a llegar por aquí. */
  get online(): boolean {
    return this.connection !== null;
  }

  connected(connection: LiveConnection): void {
    this.connection = connection;
    const again = this.connectedBefore;
    this.connectedBefore = true;
    for (const [destination, topic] of [...this.topics]) {
      this.subscribe(destination, topic);
      if (again) for (const listener of [...topic.listeners]) listener.onReconnect?.();
    }
  }

  /** La conexión se cayó, y con ella sus suscripciones. */
  disconnected(): void {
    this.connection = null;
    for (const topic of this.topics.values()) topic.subscription = null;
  }

  /** Se cerró la sesión: la siguiente conexión es de otra y no se perdió nada. */
  reset(): void {
    this.disconnected();
    this.connectedBefore = false;
  }

  private subscribe(destination: string, topic: Topic): void {
    if (!this.connection) return;
    topic.subscription = this.connection.subscribe(destination, (frame) => {
      const { type, data } = JSON.parse(frame.body) as { type: string; data: unknown };
      for (const listener of [...topic.listeners]) listener.onData(data, type);
    });
  }
}

export const live = new LiveTopics();
