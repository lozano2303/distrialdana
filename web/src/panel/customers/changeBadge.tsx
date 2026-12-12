import { panelStyles } from "../PanelLayout";
import { CHANGE_STATUS_LABEL, type ChangeStatus } from "./changeQueries";

export function changeBadge(status: ChangeStatus) {
  const tone = status === "approved" ? panelStyles.active : status === "rejected" ? panelStyles.warn : panelStyles.neutral;
  return <span className={`${panelStyles.badge} ${tone}`}>{CHANGE_STATUS_LABEL[status]}</span>;
}
