;;;;

(ns net.riajuu.observability.plugin
  (:gen-class :name net.riajuu.observability.ObservabilityPlugin
              :extends net.riajuu.observability.glue.ClojurePlugin)
  (:require [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.pprint :refer [pprint]]

            ;; mqtt
            [clojurewerkz.machine-head.client :as mh]

            ;; prometheus
            [iapetos.core :as prometheus]
            [iapetos.collector.jvm :as jvm]
            [iapetos.standalone :as standalone])
  (:import [org.bukkit.plugin.java JavaPlugin]
           [org.bukkit Bukkit World]))



(defn world-stats [^World world]
  (let [chunks (.getLoadedChunks world)]
    {:chunks (count chunks)
     :entities (-> world .getEntities count)
     :tile-entities (transduce (map #(count (.getTileEntities %))) + chunks)}))

(defn game-stats [^Bukkit server]
  (let [worlds (.getWorlds server)]
    (->> worlds
         (map world-stats)
         (apply merge-with +)
         (merge {:worlds (count worlds)}))))

(defn server-stats [^Bukkit server]
  (-> (game-stats server)
      (assoc :players (-> server .getOnlinePlayers count))
      (assoc :tps (-> server .getTPS first))))

(defn runtime-stats []
  (let [runtime (Runtime/getRuntime)]
    {:total-memory (.totalMemory runtime)
     :free-memory (.freeMemory runtime)
     :max-memory (.maxMemory runtime)}))

(defn stats [server]
  {:server (server-stats server)
   :runtime (runtime-stats)})



(defmulti make-publisher :kind)

(defmethod make-publisher :log [_]
  #(println (str %)))

(defmethod make-publisher :mqtt [{:keys [broker topic username password]}]
  (let [conn (mh/connect broker {:opts {:username username
                                        :password password
                                        :auto-reconnect true}})]
    #(->> % json/write-str (mh/publish conn topic))))

(defmethod make-publisher :prometheus [{:keys [port]}]
  (let [metrics
        {:tps (prometheus/gauge
               :minecraft/tps
               {:description "Average ticks processed per second"})
         :players (prometheus/gauge
                   :minecraft/players
                   {:description "Amount of players currently logged in"})
         :worlds (prometheus/gauge
                  :minecraft/worlds
                  {:description "Amount of worlds currently loaded"})
         :chunks (prometheus/gauge
                  :minecraft/chunks
                  {:description "Amount of chunks currently loaded, across all worlds"})
         :entities (prometheus/gauge
                    :minecraft/entities
                    {:description "Amount of entities currently loaded, across all worlds"})
         :tile-entities (prometheus/gauge
                         :minecraft/tile-entities
                         {:description "Amount of tile entities currently loaded, across all worlds"})}

        reg (as-> (prometheus/collector-registry) $
              (jvm/initialize $)
              (apply prometheus/register $ (vals metrics)))

        httpd (standalone/metrics-server reg {:port port})]

    (fn [{:keys [server]}]
      (doseq [[k {:keys [metric-id]}] metrics]
        (prometheus/observe reg metric-id (server k))))))

(defn publish-all [msg pubs]
  (doseq [pub pubs]
    (pub msg)))



(defn config-path [^JavaPlugin plugin]
  (io/file (.getDataFolder plugin) "config.edn"))

(defn read-or-create [file defaults]
  (if (.exists file)
    (->> file slurp edn/read-string (merge defaults))
    (do (io/make-parents file)
        (pprint defaults (io/writer file))
        defaults)))

(def defaults
  {:publishers [{:kind :log}]
   :refresh-rate 20})

(defn -onEnable [^JavaPlugin this]
  (let [{:keys [publishers refresh-rate]}
        (-> this config-path (read-or-create defaults))

        publishers (map make-publisher publishers)
        task #(-> this .getServer stats (publish-all publishers))]
    (-> this .getLogger (.info "Trying my best!"))
    (-> this .getServer .getScheduler (.runTaskTimer this task 0 refresh-rate))))
